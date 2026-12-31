package com.sparklab.engine.content

import com.sparklab.engine.chem.order
import com.sparklab.engine.game.BondPlan
import com.sparklab.engine.game.CheckMessage
import com.sparklab.engine.game.MissionValidator
import com.sparklab.engine.game.explanationText
import com.sparklab.engine.game.planBond
import com.sparklab.engine.model.AgeBand
import com.sparklab.engine.model.Molecule
import com.sparklab.engine.model.MissionObjectiveType
import com.sparklab.engine.model.ReactionSide
import com.sparklab.engine.model.SceneAtom
import com.sparklab.engine.model.SceneBond
import com.sparklab.engine.model.SceneState
import com.sparklab.engine.model.SuccessCondition
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Plays the real web content (app/public/data) through the Kotlin engine.
 * Each test protects a player-visible contract: if one fails, a mission
 * can't be completed or shows broken text.
 */
class RealContentPlayabilityTest {

    private val content by lazy {
        val dir = File(System.getProperty("sparklab.webDataDir") ?: error("run via Gradle"))
        ContentParser.parse(readFile = { dir.resolve(it).readText() })
    }

    /** The canvas missions; AdvancedContentTest plays the ones built from parts. */
    private val missions by lazy { content.missions.filter { it.parts == null && it.bins.isEmpty() } }

    // --- Ported from app/tests/unit/content.test.ts ---------------------

    @Test fun `every molecule and reaction has an explanation string`() {
        val keys = content.strings.filter { it.locale == "en" && it.text.isNotBlank() }.map { it.stringKey }.toSet()
        val missing = (content.molecules.map { "explanation_${it.moleculeId}" } + content.reactions.map { "explanation_${it.reactionId}" })
            .filterNot { it in keys }
        assertEquals(emptyList(), missing)
    }

    @Test fun `every molecule edge has a matching bond rule`() {
        val missing = content.molecules.flatMap { mol ->
            val g = mol.allowedBondGraph
            g.edges.mapNotNull { e ->
                val a = g.nodes[e.from].elementId
                val b = g.nodes[e.to].elementId
                val found = bondRulesForPair(content.bondRules, a, b).any { it.bondType == e.type }
                if (found) null else "${mol.moleculeId}: $a-$b ${e.type}"
            }
        }
        assertEquals(emptyList(), missing)
    }

    // --- Android-side playability checks ---------------------------------

    @Test fun `every molecule can be built through the bond planner`() {
        val unbuildable = content.molecules.filterNot { canBuild(it) }.map { it.moleculeId }
        assertEquals(emptyList(), unbuildable, "no bond order reaches the authored bond types")
    }

    @Test fun `the build search rejects impossible molecules`() {
        fun fake(nodes: List<String>, type: com.sparklab.engine.model.BondType) = content.molecules.first().copy(
            moleculeId = "fake",
            allowedBondGraph = com.sparklab.engine.model.BondGraph(
                nodes.map { com.sparklab.engine.model.BondGraph.Node(it) },
                listOf(com.sparklab.engine.model.BondGraph.Edge(0, 1, type)),
            ),
        )
        assertFalse(canBuild(fake(listOf("H", "Na"), com.sparklab.engine.model.BondType.COVALENT_SINGLE)), "no H-Na rule")
        assertFalse(canBuild(fake(listOf("H", "H"), com.sparklab.engine.model.BondType.COVALENT_DOUBLE)), "H can't double-bond")
        assertTrue(canBuild(content.moleculeById("carbon_monoxide")!!), "C≡O via upgrade")
    }

    @Test fun `mission palettes contain every element their targets need`() {
        val problems = content.missions.flatMap { m ->
            targetElements(m.successConditions).filterNot { it in m.allowedElements }.map { "${m.missionId} lacks $it" }
        }
        assertEquals(emptyList(), problems)
    }

    @Test fun `every mission passes when its target is built correctly`() {
        val failures = missions.mapNotNull { m ->
            val scene = solvedScene(m.objectiveType, m.successConditions) ?: return@mapNotNull "${m.missionId}: no solver"
            val result = MissionValidator.check(m, scene, content)
            if (result.passed) null else "${m.missionId}: ${result.message}"
        }
        assertEquals(emptyList(), failures)
    }

    @Test fun `success explanations resolve to real text`() {
        for (m in missions) {
            val result = MissionValidator.check(m, solvedScene(m.objectiveType, m.successConditions)!!, content)
            val msg = result.message
            if (msg is CheckMessage.ContentExplanations) {
                assertTrue(content.explanationText(msg.keys) != null, "${m.missionId}: ${msg.keys}")
            }
        }
    }

    @Test fun `a different known molecule does not complete a single-target mission`() {
        val makeWater = content.missions.first {
            it.objectiveType == MissionObjectiveType.BUILD_MOLECULE && MissionValidator.requiredMolecules(it) == listOf("water")
        }
        val co2 = content.moleculeById("carbon_dioxide")!!
        val result = MissionValidator.check(makeWater, sceneFor(listOf(co2)), content)
        assertFalse(result.passed)
        assertEquals(CheckMessage.WrongMolecule("carbon_dioxide", "water"), result.message)
        assertEquals(listOf("carbon_dioxide"), result.matchedMoleculeIds)
    }

    @Test fun `connection hints match what a tap would do`() {
        val c = atom("c", "C")
        val o = atom("o", "O")
        val na = atom("na", "Na")
        val scene = SceneState(listOf(c, o, na))
        val hints = com.sparklab.engine.game.connectionHints(content.bondRules, content::elementBySymbol, AgeBand.AGES_11_14, scene, "c")
        assertEquals(true, hints["o"])
        assertEquals(false, hints["na"])
        // Already-bonded partners get no ring.
        val bonded = scene.copy(bonds = listOf(SceneBond("b", "c", "o", com.sparklab.engine.model.BondType.COVALENT_DOUBLE)))
        assertFalse("o" in com.sparklab.engine.game.connectionHints(content.bondRules, content::elementBySymbol, AgeBand.AGES_11_14, bonded, "c"))
    }

    @Test fun `carbon monoxide needs the upgrade gesture`() {
        // Fresh C-O gives C=O (keeps CO₂ correct); tapping the bonded pair again upgrades to C≡O.
        val c = atom("c", "C")
        val o = atom("o", "O")
        val fresh = planBond(content.bondRules, content::elementBySymbol, AgeBand.AGES_11_14, SceneState(listOf(c, o)), "c", "o")
        assertEquals(BondPlan.Create(com.sparklab.engine.model.BondType.COVALENT_DOUBLE), fresh)
        val bonded = SceneState(listOf(c, o), listOf(SceneBond("b", "c", "o", com.sparklab.engine.model.BondType.COVALENT_DOUBLE)))
        val upgrade = planBond(content.bondRules, content::elementBySymbol, AgeBand.AGES_11_14, bonded, "c", "o")
        assertTrue(upgrade is BondPlan.Upgrade && upgrade.bondType == com.sparklab.engine.model.BondType.COVALENT_TRIPLE)
    }

    @Test fun `bonds without a rule are refused`() {
        val plan = planBond(
            content.bondRules, content::elementBySymbol, AgeBand.AGES_8_10,
            SceneState(listOf(atom("h", "H"), atom("na", "Na"))), "h", "na",
        )
        assertTrue(plan is BondPlan.Refused)
    }

    // --- helpers -----------------------------------------------------------

    private fun atom(id: String, symbol: String, side: ReactionSide? = null): SceneAtom {
        val el = content.elementBySymbol(symbol)!!
        return SceneAtom(id, symbol, 0f, 0f, el.atomicNumber, 0, el.atomicNumber, side)
    }

    /** Atoms + bonds for the given molecules, with the authored bond types. */
    private fun sceneFor(molecules: List<Molecule>, side: ReactionSide? = null, prefix: String = "m"): SceneState {
        val atoms = mutableListOf<SceneAtom>()
        val bonds = mutableListOf<SceneBond>()
        molecules.forEachIndexed { k, mol ->
            val g = mol.allowedBondGraph
            g.nodes.forEachIndexed { i, n -> atoms += atom("$prefix$k-$i", n.elementId, side) }
            g.edges.forEachIndexed { i, e -> bonds += SceneBond("$prefix$k-b$i", "$prefix$k-${e.from}", "$prefix$k-${e.to}", e.type) }
        }
        return SceneState(atoms, bonds)
    }

    private fun solvedScene(type: MissionObjectiveType, conditions: List<SuccessCondition>): SceneState? = when (type) {
        MissionObjectiveType.BUILD_MOLECULE ->
            sceneFor(conditions.filterIsInstance<SuccessCondition.BuildMolecule>().map { content.moleculeById(it.targetMoleculeId)!! })
        MissionObjectiveType.BUILD_ATOM ->
            SceneState(conditions.filterIsInstance<SuccessCondition.BuildAtom>().map { atom("a", it.targetElement) })
        MissionObjectiveType.COUNT_ATOMS ->
            SceneState(conditions.filterIsInstance<SuccessCondition.CountAtoms>().flatMap { c -> (1..c.count).map { atom("${c.element}$it", c.element) } })
        MissionObjectiveType.RUN_REACTION -> {
            val reaction = content.reactionById(conditions.filterIsInstance<SuccessCondition.RunReaction>().first().targetReactionId)!!
            fun expand(list: List<com.sparklab.engine.model.ReactantProduct>) =
                list.flatMap { rp -> List(rp.coefficient) { content.moleculeById(rp.moleculeId)!! } }
            val left = sceneFor(expand(reaction.reactants), ReactionSide.REACTANTS, "r")
            val right = sceneFor(expand(reaction.products), ReactionSide.PRODUCTS, "p")
            SceneState(left.atoms + right.atoms, left.bonds + right.bonds)
        }
        else -> null
    }

    private fun targetElements(conditions: List<SuccessCondition>): Set<String> = conditions.flatMap { c ->
        when (c) {
            is SuccessCondition.BuildMolecule -> content.moleculeById(c.targetMoleculeId)!!.allowedBondGraph.nodes.map { it.elementId }
            is SuccessCondition.RunReaction -> content.reactionById(c.targetReactionId)!!.let { r ->
                (r.reactants + r.products).flatMap { rp -> content.moleculeById(rp.moleculeId)!!.allowedBondGraph.nodes.map { it.elementId } }
            }
            is SuccessCondition.BuildAtom -> listOf(c.targetElement)
            is SuccessCondition.CountAtoms -> listOf(c.element)
            is SuccessCondition.IdentifyProperty -> emptyList()
        }
    }.toSet()

    /**
     * Simulates a player: is there SOME order of creating the molecule's
     * bonds (fresh taps plus upgrade taps) that ends with exactly the
     * authored bond types? Depth-first over bond orders, memoized per set
     * of finished bonds.
     */
    private fun canBuild(mol: Molecule): Boolean {
        val g = mol.allowedBondGraph
        val atoms = g.nodes.mapIndexed { i, n -> atom("a$i", n.elementId) }
        val failed = HashSet<Int>()

        fun search(done: Int, bonds: List<SceneBond>): Boolean {
            if (done == (1 shl g.edges.size) - 1) return true
            if (done in failed) return false
            for ((i, e) in g.edges.withIndex()) {
                if (done and (1 shl i) != 0) continue
                val a = "a${e.from}"
                val b = "a${e.to}"
                var scene = SceneState(atoms, bonds)
                var plan = planBond(content.bondRules, content::elementBySymbol, AgeBand.AGES_11_14, scene, a, b)
                if (plan !is BondPlan.Create || plan.bondType.order > e.type.order) continue
                var bond = SceneBond("b$i", a, b, plan.bondType)
                scene = scene.copy(bonds = bonds + bond)
                // Upgrade taps until the authored order is reached (or no stronger rule fits).
                while (bond.bondType.order < e.type.order) {
                    plan = planBond(content.bondRules, content::elementBySymbol, AgeBand.AGES_11_14, scene, a, b)
                    if (plan !is BondPlan.Upgrade || plan.bondType.order > e.type.order) break
                    bond = bond.copy(bondType = plan.bondType)
                    scene = scene.copy(bonds = bonds + bond)
                }
                if (bond.bondType == e.type && search(done or (1 shl i), bonds + bond)) return true
            }
            failed += done
            return false
        }
        return search(0, emptyList())
    }
}
