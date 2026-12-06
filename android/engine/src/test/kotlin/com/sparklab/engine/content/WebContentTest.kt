package com.sparklab.engine.content

import com.sparklab.engine.model.BadgeTrigger
import com.sparklab.engine.model.SuccessCondition
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Parses the web app's real content (app/public/data). If the web changes
 * content in a way the Android models can't represent, this fails first.
 */
class WebContentTest {

    private val dataDir = File(
        System.getProperty("sparklab.webDataDir") ?: error("sparklab.webDataDir not set (run via Gradle)")
    )

    private val bundle by lazy { ContentParser.parse(readFile = { name -> dataDir.resolve(name).readText() }) }

    private val localesDir get() = dataDir.resolveSibling("locales")

    @Test
    fun `serbian content translations resolve with English fallback`() {
        val sr = ContentLocalizer.fromTranslationJson(localesDir.resolve("sr-Latn/translation.json").readText())
        val mission = bundle.missions.first()
        val world = bundle.worlds.first()
        assertTrue(sr.missionTitle(mission).isNotBlank())
        assertTrue(sr.worldName(world) != world.name, "sr-Latn should translate the first world's name")
        assertEquals(mission.title, ContentLocalizer.NONE.missionTitle(mission))
    }

    @Test
    fun `web content parses and validates`() {
        assertTrue(bundle.elements.size >= 118, "all periodic-table elements")
        assertTrue(bundle.missions.isNotEmpty())
        assertTrue(bundle.worlds.isNotEmpty())
        assertTrue(bundle.molecules.isNotEmpty())
        assertTrue(bundle.bondRules.isNotEmpty())
    }

    @Test
    fun `every success condition and badge trigger maps to a known subtype`() {
        val conditions = bundle.missions.flatMap { it.successConditions }
        assertTrue(conditions.any { it is SuccessCondition.BuildMolecule })
        assertTrue(conditions.any { it is SuccessCondition.RunReaction })
        assertTrue(bundle.badges.any { it.trigger is BadgeTrigger.FirstMissionComplete })
    }

    @Test
    fun `lookups resolve`() {
        val water = assertNotNull(bundle.moleculeById("water"))
        assertEquals("H2O", water.formulaHill)
        assertEquals("H", bundle.elementBySymbol("H")?.symbol)
        assertEquals("O", bundle.elementByAtomicNumber(8)?.symbol)
        val firstWorld = bundle.worlds.first()
        assertEquals(firstWorld.missionIds.size, bundle.missionsFor(firstWorld.worldId).size)
    }

    @Test
    fun `bond rules for a pair match in either order`() {
        val ho = bondRulesForPair(bundle.bondRules, "H", "O")
        val oh = bondRulesForPair(bundle.bondRules, "O", "H")
        assertTrue(ho.isNotEmpty())
        assertEquals(ho, oh)
    }

    @Test
    fun `web content has no lint warnings`() {
        assertEquals(emptyList(), ContentValidator.lint(bundle), "fix these in app/public/data")
    }

    @Test
    fun `validator reports broken references`() {
        val broken = bundle.copy(
            missions = bundle.missions.take(1).map { it.copy(worldId = "nope", allowedMolecules = listOf("ghost")) },
        )
        val errors = ContentValidator.validate(broken)
        assertTrue(errors.any { "unknown world nope" in it })
        assertTrue(errors.any { "unknown molecule ghost" in it })
    }
}
