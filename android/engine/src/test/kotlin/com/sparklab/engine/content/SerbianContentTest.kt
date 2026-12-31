package com.sparklab.engine.content

import com.sparklab.engine.chem.validateReactionMission
import com.sparklab.engine.chem.validateSceneMolecule
import com.sparklab.engine.chem.validateSceneMolecules
import com.sparklab.engine.game.AnalysisContext
import com.sparklab.engine.game.BondPlan
import com.sparklab.engine.game.generateAdaptiveHint
import com.sparklab.engine.game.planBond
import com.sparklab.engine.model.AgeBand
import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.ReactionSide
import com.sparklab.engine.model.SceneAtom
import com.sparklab.engine.model.SceneBond
import com.sparklab.engine.model.SceneState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Serbian is a shipped language on Android: nothing a child reads may fall back to English. */
class SerbianContentTest {
    private val dir = File(System.getProperty("sparklab.webDataDir") ?: error("run via Gradle"))
    private val en by lazy { ContentParser.parse(readFile = { dir.resolve(it).readText() }) }
    private val localizer by lazy { ContentLocalizer.fromTranslationJson(dir.resolveSibling("locales/sr-Latn/translation.json").readText()) }
    private val sr by lazy { localizer.localize(en) }

    private val json by lazy { Json.parseToJsonElement(dir.resolveSibling("locales/sr-Latn/translation.json").readText()) as JsonObject }
    private fun section(name: String) = (json.getValue("content") as JsonObject).getValue(name) as JsonObject

    @Test fun `every name, badge, quiz and explanation has a Serbian text`() {
        assertEquals(en.elements.map { it.symbol }.toSet(), section("elements").keys)
        val molecules = (en.molecules + en.advancedMolecules).map { it.moleculeId }
        assertEquals(molecules.toSet(), section("molecules").keys)
        assertEquals(en.parts.map { it.partId }.toSet(), section("parts").keys)
        assertEquals(en.badges.map { it.badgeId }.toSet(), section("badges").keys)
        assertEquals((molecules + en.reactions.map { it.reactionId } + en.missions.filter { it.bins.isNotEmpty() }.map { it.missionId }).toSet(), section("explanations").keys)
        assertEquals("Vodonik", sr.elementBySymbol("H")!!.name)
        assertEquals("Voda", sr.moleculeById("water")!!.displayName)
        en.badges.zip(sr.badges) { a, b -> assertNotEquals(a.title, b.title); assertNotEquals(a.description, b.description) }
        for (m in en.missions) {
            val t = sr.missionById(m.missionId)!!
            assertNotEquals(m.title, t.title); assertNotEquals(m.brief, t.brief)
            m.hints.zip(t.hints) { a, b -> assertNotEquals(a, b, m.missionId) }
            m.bins.zip(t.bins) { a, b -> assertNotEquals(a.name, b.name) }
            val q = m.explanationQuiz ?: continue
            assertNotEquals(q.question, t.explanationQuiz!!.question, m.missionId)
            assertEquals(q.options.size, t.explanationQuiz!!.options.size)
            assertEquals(q.correctIndex, t.explanationQuiz!!.correctIndex)
            // Numbers are answers: they must not shift.
            q.options.zip(t.explanationQuiz!!.options) { a, b -> if (a.all(Char::isDigit)) assertEquals(a, b, m.missionId) else assertNotEquals(a, b, m.missionId) }
            val extra = (((section("missions").getValue(m.missionId) as JsonObject).getValue("quiz") as JsonObject).getValue("options") as JsonArray).size
            assertEquals(q.options.size, extra, m.missionId)
        }
    }

    @Test fun `translating changes only words`() {
        assertEquals(en.bondRules, sr.bondRules)
        assertEquals(en.reactions, sr.reactions)
        assertEquals(en.molecules.map { it.allowedBondGraph }, sr.molecules.map { it.allowedBondGraph })
        assertEquals(en.missions.map { it.successConditions }, sr.missions.map { it.successConditions })
        assertTrue(ContentLocalizer.NONE.localize(en) === en)
    }

    /** Placeholders must match, or a name or number would silently vanish. */
    @Test fun `every message is translated with the same parts`() {
        assertEquals(EngineMessages.keys.toSet(), section("messages").keys)
        for (key in EngineMessages.keys) {
            val text = (section("messages").getValue(key) as JsonPrimitive).content
            for (i in 0..5) if ("{$i}" in text) assertTrue(partsOf(key) > i, "$key uses {$i}")
        }
    }

    private fun partsOf(key: String): Int = when (key) {
        "bond_none", "hint_extra", "hint_several_missing" -> 2
        "hint_missing" -> 3
        "hint_several_too_many", "hint_several_too_few" -> 4
        "hint_too_many", "hint_too_few" -> 5
        "bond_full", "molecule_built", "multi_missing", "reaction_done", "hint_wrong_element", "hint_several_extra", "hint_several_shape", "hint_shape", "hint_shape_show" -> 1
        else -> 0
    }

    private fun check(message: String): String {
        val parsed = assertNotNull(EngineMessages.parse(message), "not in EngineMessages: $message")
        val out = localizer.message(message)
        assertNotEquals(message, out)
        assertTrue('{' !in out, out)
        return parsed.first
    }

    @Test fun `real engine output is recognised, whatever the scene`() {
        val seen = HashSet<String>()
        // The bundle the app uses: Serbian names inside English sentences.
        val symbols = listOf("H", "O", "C", "N", "Na", "Cl", "He", "Fe")
        fun atom(id: Int, e: String, side: ReactionSide? = null) = SceneAtom("$id", e, 0f, 0f, 1, 0, 1, side)
        val rnd = kotlin.random.Random(7)
        repeat(4000) {
            val atoms = List(rnd.nextInt(0, 7)) { i -> atom(i, symbols[rnd.nextInt(symbols.size)], if (rnd.nextBoolean()) ReactionSide.REACTANTS else ReactionSide.PRODUCTS) }
            val bonds = mutableListOf<SceneBond>()
            repeat(rnd.nextInt(0, 7)) {
                if (atoms.size < 2) return@repeat
                val (a, b) = atoms.shuffled(rnd)
                when (val p = planBond(sr.bondRules, sr::elementBySymbol, AgeBand.AGES_11_14, SceneState(atoms, bonds), a.id, b.id)) {
                    is BondPlan.Create -> bonds += SceneBond("b${bonds.size}", a.id, b.id, p.bondType)
                    is BondPlan.Refused -> seen += check(p.explanation)
                    else -> Unit
                }
            }
            seen += check(validateSceneMolecule(sr.molecules, atoms, bonds).explanation)
            seen += check(validateSceneMolecules(sr.molecules, listOf("water", "sodium_chloride"), atoms, bonds).explanation)
            seen += check(validateReactionMission(sr.reactions[rnd.nextInt(sr.reactions.size)], sr.molecules, atoms, bonds, 0f).explanation)
            val mission = sr.missions[rnd.nextInt(sr.missions.size)]
            seen += check(generateAdaptiveHint(AnalysisContext(mission, atoms, bonds, sr.molecules, sr.elements), rnd.nextInt(3), emptyList()).text)
        }
        // Rare in random scenes: built on purpose.
        for (m in sr.molecules) {
            val g = m.allowedBondGraph
            val atoms = g.nodes.mapIndexed { i, n -> atom(i, n.elementId) }
            val bonds = g.edges.mapIndexed { i, e -> SceneBond("b$i", "${e.from}", "${e.to}", e.type) }
            seen += check(validateSceneMolecule(sr.molecules, atoms, bonds).explanation)
            seen += check(validateSceneMolecules(sr.molecules, listOf(m.moleculeId), atoms, bonds).explanation)
            val extra = atoms + atom(99, "Fe")
            seen += check(validateSceneMolecules(sr.molecules, listOf(m.moleculeId), extra, bonds).explanation)
        }
        fun hint(missionId: String, atoms: List<SceneAtom>, bonds: List<SceneBond>) = (0..2).forEach { used ->
            seen += check(generateAdaptiveHint(AnalysisContext(sr.missionById(missionId)!!, atoms, bonds, sr.molecules, sr.elements), used, emptyList()).text)
        }
        fun bond(a: Int, b: Int, t: BondType = BondType.COVALENT_SINGLE) = SceneBond("$a-$b", "$a", "$b", t)
        // The catch-all needs a mission the engine can't judge.
        val odd = sr.missionById("f01_build_h_atom")!!.copy(successConditions = emptyList())
        seen += check(generateAdaptiveHint(AnalysisContext(odd, listOf(atom(0, "H")), emptyList(), sr.molecules, sr.elements), 0, emptyList()).text)
        // Two CH₃ halves: everything is bonded, but the carbons still want each other.
        hint("c12_carbon_chains", listOf("C", "C", "H", "H", "H", "H", "H", "H").mapIndexed { i, e -> atom(i, e) }, (2..4).map { bond(0, it) } + (5..7).map { bond(1, it) })
        // H₂ + O₂ instead of H₂O₂: every atom is satisfied, but it's the wrong shape.
        hint("c12_make_hydrogen_peroxide", listOf("H", "H", "O", "O").mapIndexed { i, e -> atom(i, e) }, listOf(bond(0, 1), bond(2, 3, BondType.COVALENT_DOUBLE)))
        // Salt and water with the partners swapped: Na–O–H and H–Cl.
        hint("c03_ionic_vs_covalent", listOf("Na", "O", "H", "H", "Cl").mapIndexed { i, e -> atom(i, e) }, listOf(bond(0, 1, BondType.IONIC), bond(1, 2), bond(3, 4)))
        // Everything needed is there, plus an atom that belongs to neither molecule.
        hint("c03_ionic_vs_covalent", listOf("Na", "O", "H", "H", "Cl", "Fe").mapIndexed { i, e -> atom(i, e) }, emptyList())
        // A finished reaction, and the same with the reactants left unbonded.
        val water = sr.reactionById("water_formation")!!
        val left = listOf("H", "H", "H", "H", "O", "O").mapIndexed { i, e -> atom(i, e, ReactionSide.REACTANTS) }
        val right = listOf("O", "H", "H", "O", "H", "H").mapIndexed { i, e -> atom(10 + i, e, ReactionSide.PRODUCTS) }
        val made = listOf(bond(10, 11), bond(10, 12), bond(13, 14), bond(13, 15))
        seen += check(validateReactionMission(water, sr.molecules, left + right, made, 0f).explanation)
        seen += check(validateReactionMission(water, sr.molecules, left + right, made + bond(0, 1) + bond(2, 3) + bond(4, 5, BondType.COVALENT_DOUBLE), 0f).explanation)
        assertEquals(emptySet(), EngineMessages.keys.toSet() - seen)
    }

    @Test fun `messages read naturally with names filled in`() {
        assertEquals("Vodonik i Natrijum ne grade vezu u ovoj lekciji.", localizer.message("Vodonik and Natrijum do not form a bond in this lesson."))
        assertEquals("Voda: potrebno je 2 H, a na tabli je 1. Dodaj još: 1.", localizer.message("You have 1 H atom, but Voda needs 2. Add 1 more."))
        assertEquals("Something new.", localizer.message("Something new."))
        assertEquals("No atoms in the scene.", ContentLocalizer.NONE.message("No atoms in the scene."))
    }
}
