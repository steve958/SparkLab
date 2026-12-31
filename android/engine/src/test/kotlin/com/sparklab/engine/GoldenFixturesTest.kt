package com.sparklab.engine

import com.sparklab.engine.chem.buildAtom
import com.sparklab.engine.chem.validateBond
import com.sparklab.engine.chem.validateReactionMission
import com.sparklab.engine.chem.validateSceneMolecule
import com.sparklab.engine.chem.validateSceneMolecules
import com.sparklab.engine.chem.validateTargetMolecule
import com.sparklab.engine.content.ContentBundle
import com.sparklab.engine.content.ContentParser
import com.sparklab.engine.game.AnalysisContext
import com.sparklab.engine.game.BadgeEvalContext
import com.sparklab.engine.game.analyzeAttempt
import com.sparklab.engine.game.calculateScore
import com.sparklab.engine.game.evaluateBadges
import com.sparklab.engine.game.generateAdaptiveHint
import com.sparklab.engine.game.BondPlan
import com.sparklab.engine.game.MissionValidator
import com.sparklab.engine.game.PartsBuilder
import com.sparklab.engine.game.planBond
import com.sparklab.engine.model.SceneState
import com.sparklab.engine.model.AgeBand
import com.sparklab.engine.model.AttemptOutcome
import com.sparklab.engine.model.AttemptRecord
import com.sparklab.engine.model.BadgeAward
import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.HintAction
import com.sparklab.engine.model.MissionProgress
import com.sparklab.engine.model.ReactionSide
import com.sparklab.engine.model.SceneAtom
import com.sparklab.engine.model.SceneBond
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.io.File
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Shared golden fixtures (app/tests/fixtures/engine/\*.json). The web runs
 * the same cases in tests/unit/golden.test.ts; both use the real content in
 * public/data. A case failing on one platform only means the engines have
 * drifted. Format: app/tests/fixtures/engine/README.md.
 */
@RunWith(Parameterized::class)
class GoldenFixturesTest(private val file: String, private val name: String, private val case: JsonObject) {

    companion object {
        private val fixturesDir by lazy {
            File(System.getProperty("sparklab.goldenFixturesDir") ?: error("run via Gradle"))
        }

        private val content: ContentBundle by lazy {
            val dir = File(System.getProperty("sparklab.webDataDir") ?: error("run via Gradle"))
            ContentParser.parse(readFile = { dir.resolve(it).readText() })
        }

        @JvmStatic
        @Parameterized.Parameters(name = "{0} / {1}")
        fun cases(): List<Array<Any>> {
            val files = fixturesDir.listFiles { f -> f.extension == "json" }.orEmpty().sortedBy { it.name }
            check(files.isNotEmpty()) { "no fixtures in $fixturesDir" }
            return files.flatMap { f ->
                Json.parseToJsonElement(f.readText()).jsonArray.map { c ->
                    arrayOf<Any>(f.name, c.jsonObject.getValue("name").jsonPrimitive.content, c.jsonObject)
                }
            }
        }
    }

    @Test fun matchesExpectation() {
        val actual = run(case.getValue("fn").jsonPrimitive.content, case.getValue("input").jsonObject)
        for ((key, want) in case.getValue("expect").jsonObject) {
            assertTrue(key in actual, "unknown result key \"$key\" in $file / $name")
            val got = actual.getValue(key)
            if (!jsonEquals(want, got)) fail("$file / $name: $key expected $want but was $got")
        }
    }

    // --- Running a case ---------------------------------------------------

    private fun run(fn: String, i: JsonObject): JsonObject = when (fn) {
        "validateBond" -> {
            val r = validateBond(
                content.bondRules, element(i.str("a")), element(i.str("b")), AgeBand.AGES_8_10,
                i.int("existingA"), i.int("existingB"), i["includeUpgradeOnly"]?.jsonPrimitive?.boolean ?: false,
            )
            obj(
                "valid" to r.valid, "bondType" to enumJson(BondType.serializer(), r.bondType),
                "formalChargeA" to r.formalChargeA, "formalChargeB" to r.formalChargeB, "explanation" to r.explanation,
            )
        }
        "validateSceneMolecule" -> {
            val (atoms, bonds) = scene(i)
            val r = validateSceneMolecule(content.molecules, atoms, bonds)
            obj("matches" to r.matches, "matchedMoleculeId" to r.matchedMoleculeId, "explanation" to r.explanation)
        }
        "validateTargetMolecule" -> {
            val (atoms, bonds) = scene(i)
            val r = validateTargetMolecule(content.molecules, i.strOrNull("target"), atoms, bonds)
            obj(
                "matches" to r.matches, "matchedMoleculeId" to r.matchedMoleculeId,
                "explanation" to r.explanation, "wrongMoleculeId" to r.wrongMoleculeId,
            )
        }
        "validateSceneMolecules" -> {
            val (atoms, bonds) = scene(i)
            val required = i.getValue("required").jsonArray.map { it.jsonPrimitive.content }
            val r = validateSceneMolecules(content.molecules, required, atoms, bonds)
            obj(
                "matches" to r.matches, "matchedMoleculeIds" to r.matchedMoleculeIds,
                "missingMoleculeIds" to r.missingMoleculeIds, "unmatchedComponents" to r.unmatchedComponents,
                "explanation" to r.explanation,
            )
        }
        "validateReactionMission" -> {
            val (atoms, bonds) = scene(i)
            val reaction = content.reactionById(i.str("reactionId")) ?: error("unknown reaction ${i.str("reactionId")}")
            val r = validateReactionMission(reaction, content.molecules, atoms, bonds, i.getValue("centerX").jsonPrimitive.float)
            obj(
                "success" to r.success, "conserved" to r.conservation.conserved, "productsValid" to r.productsValid,
                "reactantsValid" to r.reactantsValid, "explanation" to r.explanation,
            )
        }
        "calculateScore" -> {
            val r = calculateScore(
                i.getValue("missionCorrect").jsonPrimitive.boolean, i.int("hintsUsed"),
                i.getValue("explanationCorrect").jsonPrimitive.booleanOrNull, i.int("attempts"),
            )
            obj("stars" to r.stars, "correctness" to r.correctness, "independenceScore" to r.independenceScore, "explanationCorrect" to r.explanationCorrect)
        }
        "buildAtom" -> {
            val r = buildAtom(content.elements, i.int("protons"), i.int("neutrons"), i.int("electrons"))
            obj("symbol" to r.element.symbol, "charge" to r.charge, "massNumber" to r.massNumber, "isValid" to r.isValid)
        }
        "analyzeAttempt" -> {
            val r = analyzeAttempt(context(i))
            obj(
                "outcome" to enumJson(AttemptOutcome.serializer(), r.outcome), "detail" to r.detail,
                "highlightAtomIds" to r.highlightAtomIds,
            )
        }
        "generateAdaptiveHint" -> {
            val attempts = i.getValue("attempts").jsonArray.mapIndexed { n, o ->
                AttemptRecord(timestamp = n.toLong(), outcome = Json.decodeFromJsonElement(AttemptOutcome.serializer(), o))
            }
            val r = generateAdaptiveHint(context(i), i.int("hintsUsed"), attempts)
            obj("tier" to r.tier, "action" to enumJson(HintAction.serializer(), r.action), "text" to r.text)
        }
        "evaluateBadges" -> {
            val progress = i.getValue("progress").jsonArray.map {
                val (missionId, stars) = it.jsonArray
                val s = stars.jsonPrimitive.int
                MissionProgress("p", missionId.jsonPrimitive.content, s, if (s > 0) 1L else null, 1, 1.0)
            }
            val earned = evaluateBadges(
                content.badges,
                BadgeEvalContext(
                    justCompleted = i.strOrNull("justCompleted")?.let(::mission),
                    starsEarned = i.int("starsEarned"),
                    hintsUsed = i.int("hintsUsed"),
                    matchedMoleculeId = i.strOrNull("matchedMoleculeId"),
                    allProgress = progress,
                    allMissions = content.missions,
                    allDiscoveries = emptyList(),
                    alreadyEarned = i.getValue("alreadyEarned").jsonArray.map { BadgeAward("p", it.jsonPrimitive.content, 0) },
                ),
            )
            obj("badgeIds" to earned.map { it.badgeId })
        }
        "planBond" -> {
            val (atoms, bonds) = scene(i)
            val p = planBond(content.bondRules, content::elementBySymbol, AgeBand.AGES_8_10, SceneState(atoms, bonds), i.str("a"), i.str("b"))
            val (kind, type, explanation) = when (p) {
                is BondPlan.Create -> Triple("create", p.bondType, null)
                is BondPlan.Upgrade -> Triple("upgrade", p.bondType, null)
                is BondPlan.AlreadyStrongest -> Triple("already-strongest", null, null)
                is BondPlan.Refused -> Triple("refused", null, p.explanation)
            }
            obj("kind" to kind, "bondType" to enumJson(BondType.serializer(), type), "explanation" to explanation)
        }
        "checkParts" -> {
            val (atoms, bonds) = scene(i)
            val target = content.moleculeById(content.missionById(i.str("missionId"))!!.allowedMolecules.single())!!
            when (val r = PartsBuilder.check(SceneState(atoms, bonds), target)) {
                PartsBuilder.Check.Correct -> obj("kind" to "correct")
                PartsBuilder.Check.Empty -> obj("kind" to "empty")
                PartsBuilder.Check.Isomer -> obj("kind" to "isomer")
                is PartsBuilder.Check.Separate -> obj("kind" to "separate", "pieces" to r.pieces)
                is PartsBuilder.Check.WrongFormula -> obj("kind" to "wrong-formula", "yours" to r.yours, "target" to r.target)
                is PartsBuilder.Check.WrongHydrogens -> obj("kind" to "wrong-hydrogens", "yours" to r.yours, "target" to r.target)
            }
        }
        "misplaced" -> {
            val answers = i.getValue("answers").jsonArray.associate { it.jsonArray[0].jsonPrimitive.content to it.jsonArray[1].jsonPrimitive.int }
            obj("moleculeIds" to MissionValidator.misplaced(content.missionById(i.str("missionId"))!!, answers).toList())
        }
        else -> error("fixture uses unknown fn \"$fn\"")
    }

    private fun element(symbol: String) = content.elementBySymbol(symbol) ?: error("unknown element $symbol")

    private fun mission(id: String) = content.missionById(id) ?: error("unknown mission $id")

    private fun context(i: JsonObject): AnalysisContext {
        val (atoms, bonds) = scene(i)
        return AnalysisContext(mission(i.str("missionId")), atoms, bonds, content.molecules, content.elements, content.reactions)
    }

    /** Expands the compact scene: atoms `[id, symbol, x, y, side?]`, bonds `[a, b, type]`. */
    private fun scene(i: JsonObject): Pair<List<SceneAtom>, List<SceneBond>> {
        val s = i.getValue("scene").jsonObject
        val atoms = s.getValue("atoms").jsonArray.map {
            val a = it.jsonArray
            val symbol = a[1].jsonPrimitive.content
            val z = if (PartsBuilder.isGroup(symbol)) 0 else element(symbol).atomicNumber
            SceneAtom(
                id = a[0].jsonPrimitive.content, elementId = symbol,
                x = a[2].jsonPrimitive.float, y = a[3].jsonPrimitive.float,
                protons = z, neutrons = 0, electrons = z,
                side = a.getOrNull(4)?.let { side -> Json.decodeFromJsonElement(ReactionSide.serializer(), side) },
            )
        }
        val bonds = s.getValue("bonds").jsonArray.mapIndexed { n, it ->
            val b = it.jsonArray
            SceneBond("b$n", b[0].jsonPrimitive.content, b[1].jsonPrimitive.content, Json.decodeFromJsonElement(BondType.serializer(), b[2]))
        }
        return atoms to bonds
    }

    // --- JSON helpers -----------------------------------------------------

    private fun JsonObject.str(key: String) = getValue(key).jsonPrimitive.content
    private fun JsonObject.strOrNull(key: String) = (get(key) as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content
    private fun JsonObject.int(key: String) = getValue(key).jsonPrimitive.int

    private fun <T> enumJson(serializer: KSerializer<T>, value: T?): JsonElement =
        if (value == null) JsonNull else Json.encodeToJsonElement(serializer, value)

    private fun obj(vararg pairs: Pair<String, Any?>) = JsonObject(pairs.associate { (k, v) -> k to toJson(v) })

    private fun toJson(v: Any?): JsonElement = when (v) {
        null -> JsonNull
        is JsonElement -> v
        is Boolean -> JsonPrimitive(v)
        is Number -> JsonPrimitive(v)
        is String -> JsonPrimitive(v)
        is List<*> -> JsonArray(v.map(::toJson))
        else -> error("unsupported result value $v")
    }

    /** Deep equality where numbers compare numerically (1 == 1.0), like JS. */
    private fun jsonEquals(a: JsonElement, b: JsonElement): Boolean = when {
        a is JsonNull || b is JsonNull -> a is JsonNull && b is JsonNull
        a is JsonArray && b is JsonArray -> a.size == b.size && a.indices.all { jsonEquals(a[it], b[it]) }
        a is JsonObject && b is JsonObject -> a.keys == b.keys && a.keys.all { jsonEquals(a.getValue(it), b.getValue(it)) }
        a is JsonPrimitive && b is JsonPrimitive -> {
            val x = a.doubleOrNull.takeUnless { a.isString }
            val y = b.doubleOrNull.takeUnless { b.isString }
            if (x != null && y != null) x == y else a.isString == b.isString && a.content == b.content
        }
        else -> false
    }
}
