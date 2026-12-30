package com.sparklab.engine.game

import com.sparklab.engine.chem.GraphMatcher
import com.sparklab.engine.content.ContentBundle
import com.sparklab.engine.model.AgeBand
import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.Mission
import com.sparklab.engine.model.Molecule
import com.sparklab.engine.model.ReactantProduct
import com.sparklab.engine.model.Reaction
import com.sparklab.engine.model.ReactionSide
import com.sparklab.engine.model.SceneAtom
import com.sparklab.engine.model.SceneBond
import com.sparklab.engine.model.SceneState
import com.sparklab.engine.model.SuccessCondition

/**
 * Rules of the reaction chamber (Android only; the web still builds both
 * sides by hand). The player loads whole reactant molecules, sparks them,
 * and rebuilds the SAME atoms into the products.
 *
 * It stays an ordinary [SceneState], so [MissionValidator], autosave,
 * scoring and undo work unchanged: loaded atoms are stamped REACTANTS, and
 * the spark adds a loose copy of each one stamped PRODUCTS. From then on
 * only the copies are shown and edited; the originals are the "before"
 * picture the validator compares against. Atoms are therefore conserved by
 * construction.
 */
class ReactionChamber(val reaction: Reaction, private val content: ContentBundle) {

    data class Made(val moleculeId: String, val atomIds: Set<String>)

    /**
     * The chamber before the spark, with a place for every molecule of the
     * recipe. [scene] holds the loaded molecules plus stand-ins for the
     * missing ones; [slots] maps each atom in it to its molecule.
     */
    data class Recipe(val scene: SceneState, val slots: Map<String, String>)

    /** What happens when a swipe passes from one atom to the next. */
    sealed interface Join {
        /** [fits] is false when the bond leads to no product still needed (O=O while burning methane). */
        data class NewBond(val type: BondType, val fits: Boolean) : Join
        /** Already bonded: the swipe just moves on (H, N, H, N, H builds ammonia in one go). */
        data object Passed : Join
        data class Refused(val explanation: String) : Join
    }

    fun molecule(id: String): Molecule = content.moleculeById(id) ?: error("Unknown molecule $id")

    /** "H₂" for hydrogen_gas, as written in the equation. Works in every language, unlike the English displayName. */
    fun formula(moleculeId: String): String {
        val (left, right) = equationParts(reaction)
        val ids = (reaction.reactants + reaction.products).map { it.moleculeId }
        return (left + right)[ids.indexOf(moleculeId)].dropWhile { it in '0'..'9' }
    }

    // --- Phase ------------------------------------------------------------

    fun isSparked(scene: SceneState) = scene.atoms.any { it.side == ReactionSide.PRODUCTS }

    /** What is in the chamber now: the reactants before the spark, the rebuilt atoms after it. */
    fun live(scene: SceneState): SceneState {
        val side = if (isSparked(scene)) ReactionSide.PRODUCTS else ReactionSide.REACTANTS
        val atoms = scene.atoms.filter { it.side == side }
        val ids = atoms.mapTo(HashSet()) { it.id }
        return SceneState(atoms, scene.bonds.filter { it.atomAId in ids && it.atomBId in ids })
    }

    private fun loadedMolecules(scene: SceneState): List<Made> {
        val atoms = scene.atoms.filter { it.side == ReactionSide.REACTANTS }
        return matches(SceneState(atoms, scene.bonds), reaction.reactants)
    }

    /** moleculeId → how many are loaded. */
    fun loaded(scene: SceneState): Map<String, Int> = loadedMolecules(scene).groupingBy { it.moleculeId }.eachCount()

    /** Always the same molecules in the same order, so laying it out gives every molecule a fixed place. */
    fun recipe(scene: SceneState): Recipe {
        val loaded = loadedMolecules(scene).groupBy { it.moleculeId }
        val atoms = mutableListOf<SceneAtom>()
        val bonds = mutableListOf<SceneBond>()
        val slots = LinkedHashMap<String, String>()
        for (r in reaction.reactants) for (n in 0 until r.coefficient) {
            val real = loaded[r.moleculeId]?.getOrNull(n)
            if (real != null) {
                atoms += scene.atoms.filter { it.id in real.atomIds }
                bonds += scene.bonds.filter { it.atomAId in real.atomIds }
                real.atomIds.forEach { slots[it] = r.moleculeId }
            } else {
                val graph = molecule(r.moleculeId).allowedBondGraph
                fun id(i: Int) = "slot-${r.moleculeId}-$n-$i"
                graph.nodes.forEachIndexed { i, node ->
                    atoms += SceneAtom(id(i), node.elementId, 0f, 0f, 0, 0, 0, ReactionSide.REACTANTS)
                    slots[id(i)] = r.moleculeId
                }
                graph.edges.forEachIndexed { i, e -> bonds += SceneBond("${id(0)}-bond$i", id(e.from), id(e.to), e.type) }
            }
        }
        return Recipe(SceneState(atoms, bonds), slots)
    }

    fun isLoaded(scene: SceneState): Boolean = loaded(scene).let { l -> reaction.reactants.all { l[it.moleculeId] == it.coefficient } }

    /** Finished product molecules, never more than the equation asks for. */
    fun made(scene: SceneState): List<Made> = if (isSparked(scene)) matches(live(scene), reaction.products) else emptyList()

    fun isComplete(scene: SceneState): Boolean = isSparked(scene) && made(scene).sumOf { it.atomIds.size } == live(scene).atoms.size

    /** The next product still to make, or null when all are made. */
    fun nextProduct(scene: SceneState): Molecule? {
        val counts = made(scene).groupingBy { it.moleculeId }.eachCount()
        return reaction.products.firstOrNull { (counts[it.moleculeId] ?: 0) < it.coefficient }?.let { molecule(it.moleculeId) }
    }

    private fun matches(scene: SceneState, wanted: List<ReactantProduct>): List<Made> {
        val room = wanted.associate { it.moleculeId to it.coefficient }.toMutableMap()
        val candidates = wanted.map { molecule(it.moleculeId) }
        return GraphMatcher.findConnectedComponents(scene.atoms, scene.bonds).mapNotNull { ids ->
            val id = GraphMatcher.matchComponentToMolecule(ids, scene.atoms, scene.bonds, candidates) ?: return@mapNotNull null
            if ((room[id] ?: 0) <= 0) return@mapNotNull null
            room[id] = room.getValue(id) - 1
            Made(id, ids.toSet())
        }
    }

    // --- Edits (each one undo step) ----------------------------------------

    /** Drops one whole [moleculeId] in; unchanged when the recipe already has enough. */
    fun load(history: SceneHistory, moleculeId: String, newId: () -> String): SceneHistory {
        val wanted = reaction.reactants.firstOrNull { it.moleculeId == moleculeId } ?: return history
        if (isSparked(history.scene) || (loaded(history.scene)[moleculeId] ?: 0) >= wanted.coefficient) return history
        val graph = molecule(moleculeId).allowedBondGraph
        val atoms = graph.nodes.map { node ->
            val z = content.elementBySymbol(node.elementId)?.atomicNumber ?: 0
            SceneAtom(newId(), node.elementId, 0f, 0f, protons = z, neutrons = 0, electrons = z, side = ReactionSide.REACTANTS)
        }
        val bonds = graph.edges.map { SceneBond(newId(), atoms[it.from].id, atoms[it.to].id, it.type) }
        return history.execute(SceneCommand.Batch(atoms.map { SceneCommand.AddAtom(it) } + bonds.map { SceneCommand.AddBond(it) }))
    }

    /** Breaks every bond: adds the loose PRODUCTS copies. Unchanged until everything is loaded. */
    fun spark(history: SceneHistory): SceneHistory {
        if (isSparked(history.scene) || !isLoaded(history.scene)) return history
        return history.execute(
            SceneCommand.Batch(history.scene.atoms.map { SceneCommand.AddAtom(it.copy(id = LOOSE + it.id, side = ReactionSide.PRODUCTS)) }),
        )
    }

    /** Same chemistry as two taps on the normal canvas ([planBond]), but never upgrades an existing bond. */
    fun planJoin(scene: SceneState, ageBand: AgeBand, fromId: String, toId: String): Join =
        when (val plan = planBond(content.bondRules, content::elementBySymbol, ageBand, scene, fromId, toId)) {
            is BondPlan.Create -> Join.NewBond(
                plan.bondType,
                fits = !isDeadEnd(scene.copy(bonds = scene.bonds + SceneBond("planned", fromId, toId, plan.bondType)), toId),
            )
            is BondPlan.Upgrade, is BondPlan.AlreadyStrongest -> Join.Passed
            is BondPlan.Refused -> Join.Refused(plan.explanation)
        }

    fun join(history: SceneHistory, bonds: List<SceneBond>): SceneHistory =
        if (bonds.isEmpty()) history else history.execute(SceneCommand.Batch(bonds.map { SceneCommand.AddBond(it) }))

    // --- Help ---------------------------------------------------------------

    /**
     * True when the piece holding [atomId] can no longer grow into a product
     * that is still needed (H–H while making water): it has too many of an
     * element, or a bond no product has.
     */
    fun isDeadEnd(scene: SceneState, atomId: String): Boolean {
        val live = live(scene)
        val made = made(scene)
        if (made.any { atomId in it.atomIds }) return false
        val ids = GraphMatcher.findConnectedComponents(live.atoms, live.bonds).firstOrNull { atomId in it }?.toSet() ?: return false
        if (ids.size < 2) return false
        val elements = live.atoms.filter { it.id in ids }.associate { it.id to it.elementId }
        val counts = elements.values.groupingBy { it }.eachCount()
        val pairs = live.bonds.filter { it.atomAId in ids }.groupingBy { pair(elements.getValue(it.atomAId), elements.getValue(it.atomBId)) }.eachCount()
        val madeCounts = made.groupingBy { it.moleculeId }.eachCount()
        return reaction.products.filter { (madeCounts[it.moleculeId] ?: 0) < it.coefficient }.none { product ->
            val g = molecule(product.moleculeId).allowedBondGraph
            val have = g.nodes.groupingBy { it.elementId }.eachCount()
            val havePairs = g.edges.groupingBy { pair(g.nodes[it.from].elementId, g.nodes[it.to].elementId) }.eachCount()
            counts.all { (e, n) -> (have[e] ?: 0) >= n } && pairs.all { (p, n) -> (havePairs[p] ?: 0) >= n }
        }
    }

    private fun pair(a: String, b: String) = if (a < b) a to b else b to a

    /** Unmade atoms that can become [target]: the ones a hint should light up. Loose atoms first. */
    fun atomsFor(scene: SceneState, target: Molecule): List<String> {
        val used = made(scene).flatMapTo(HashSet()) { it.atomIds }
        val live = live(scene)
        val free = live.atoms.filter { it.id !in used }.sortedBy { a -> live.bonds.count { it.atomAId == a.id || it.atomBId == a.id } }
        return target.allowedBondGraph.nodes.groupingBy { it.elementId }.eachCount()
            .flatMap { (e, n) -> free.filter { it.elementId == e }.take(n) }.map { it.id }
    }

    /**
     * True when a restored save can continue here. Saves made before the
     * chamber existed hold hand-built sides, which don't fit.
     */
    fun accepts(scene: SceneState): Boolean {
        val before = scene.atoms.filter { it.side == ReactionSide.REACTANTS }
        if (before.size != loaded(scene).entries.sumOf { (id, n) -> molecule(id).allowedBondGraph.nodes.size * n }) return false
        val after = scene.atoms.filter { it.side != ReactionSide.REACTANTS }
        return after.isEmpty() || (isLoaded(scene) && after.mapTo(HashSet()) { it.id } == before.mapTo(HashSet()) { LOOSE + it.id })
    }

    companion object {
        private const val LOOSE = "loose-"

        /** The same atom before and after the spark, so the UI can animate it across. */
        fun identity(atomId: String) = atomId.removePrefix(LOOSE)

        fun forMission(mission: Mission, content: ContentBundle): ReactionChamber? =
            mission.successConditions.filterIsInstance<SuccessCondition.RunReaction>().firstOrNull()
                ?.let { content.reactionById(it.targetReactionId) }?.let { ReactionChamber(it, content) }

        /** Elements to swipe through, in order, to build [molecule] in one go: H, O, H or H, N, H, N, H. */
        fun swipeOrder(molecule: Molecule): List<Int> {
            val g = molecule.allowedBondGraph
            fun neighbours(i: Int) = g.edges.mapNotNull { if (it.from == i) it.to else if (it.to == i) it.from else null }
            val walk = mutableListOf<Int>()
            val seen = HashSet<Int>()
            fun visit(i: Int) {
                seen += i
                walk += i
                for (n in neighbours(i)) if (n !in seen) { visit(n); walk += i }
            }
            visit(g.nodes.indices.minByOrNull { neighbours(it).size } ?: return emptyList())
            // Drop the way back after the last new atom.
            val last = seen.maxOf { walk.indexOf(it) }
            return walk.take(last + 1)
        }

        /** "2H₂ + O₂ → 2H₂O" → [["2H₂", "O₂"], ["2H₂O"]]. */
        fun equationParts(reaction: Reaction): Pair<List<String>, List<String>> {
            val sides = reaction.equationDisplay.split("→").map { side -> side.split(" + ").map { it.trim() } }
            return sides.first() to sides.last()
        }
    }
}
