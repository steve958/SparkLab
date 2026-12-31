package com.sparklab.engine.content

import com.sparklab.engine.model.LocalizedString
import com.sparklab.engine.model.Mission
import com.sparklab.engine.model.Molecule
import com.sparklab.engine.model.MoleculePart
import com.sparklab.engine.model.World
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.decodeFromString

/**
 * Parses and validates the content JSON. Platform-neutral: the caller
 * supplies a function that returns a file's text (Android reads assets, JVM
 * tests read the web app's public/data directory).
 */
object ContentParser {

    /** File names inside `data/`, identical to app/public/data. */
    object Files {
        const val ELEMENTS = "elements.json"
        const val BOND_RULES = "bond_rules.json"
        const val MOLECULES = "molecules.json"
        const val REACTIONS = "reactions.json"
        const val MISSIONS = "missions.json"
        const val WORLDS = "worlds.json"
        const val STRINGS = "strings.json"
        const val BADGES = "badges.json"
        const val MASTERY_CHECKS = "mastery_checks.json"

        /** The advanced world. The web app doesn't read this file (yet). */
        const val ADVANCED = "advanced.json"
    }

    @Serializable
    private class Advanced(
        val worlds: List<World>,
        val missions: List<Mission>,
        val parts: List<MoleculePart>,
        val molecules: List<Molecule>,
        val strings: List<LocalizedString>,
    )

    /**
     * Unknown keys are ignored so the web can add fields first. Enum values
     * and required fields are strict, so content the Android models can't
     * represent fails loudly (in the JVM content test) instead of silently.
     */
    val json: Json = Json {
        ignoreUnknownKeys = true
    }

    /**
     * Throws [ContentValidationException] on web-parity validation errors.
     * Lint warnings (see [ContentValidator.lint]) go to [onWarning].
     */
    fun parse(
        readFile: (fileName: String) -> String,
        onWarning: (String) -> Unit = {},
    ): ContentBundle {
        val advanced = json.decodeFromString<Advanced>(readFile(Files.ADVANCED))
        val bundle = ContentBundle(
            elements = json.decodeFromString(readFile(Files.ELEMENTS)),
            bondRules = json.decodeFromString(readFile(Files.BOND_RULES)),
            molecules = json.decodeFromString(readFile(Files.MOLECULES)),
            reactions = json.decodeFromString(readFile(Files.REACTIONS)),
            missions = json.decodeFromString<List<Mission>>(readFile(Files.MISSIONS)) + advanced.missions,
            worlds = json.decodeFromString<List<World>>(readFile(Files.WORLDS)) + advanced.worlds,
            strings = json.decodeFromString<List<LocalizedString>>(readFile(Files.STRINGS)) + advanced.strings,
            badges = json.decodeFromString(readFile(Files.BADGES)),
            masteryChecks = json.decodeFromString(readFile(Files.MASTERY_CHECKS)),
            advancedMolecules = advanced.molecules,
            parts = advanced.parts,
        )
        val errors = ContentValidator.validate(bundle)
        if (errors.isNotEmpty()) throw ContentValidationException(errors)
        ContentValidator.lint(bundle).forEach(onWarning)
        return bundle
    }
}

class ContentValidationException(val errors: List<String>) :
    IllegalStateException("Content validation failed:\n" + errors.joinToString("\n"))
