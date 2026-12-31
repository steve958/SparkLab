package com.sparklab.engine.game

import com.sparklab.engine.model.BondGraph
import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.Molecule
import com.sparklab.engine.model.MoleculePart
import com.sparklab.engine.model.SceneAtom
import com.sparklab.engine.model.SceneBond
import com.sparklab.engine.model.SceneState

/**
 * Rules for the advanced missions (Android only). The scene holds just the
 * heavy atoms: hydrogens fill whatever bonds an atom has left, as in the
 * structures chemists draw. That keeps caffeine at 14 atoms instead of 24.
 *
 * Simple valences replace bond_rules.json here, so the content of the
 * children's missions and the sandbox isn't affected.
 */
object PartsBuilder {
    private val VALENCE = mapOf("C" to 4, "N" to 3, "O" to 2, "S" to 2)

    fun valence(element: String): Int = VALENCE[element] ?: 0

    val BondType.sticks: Int
        get() = when (this) {
            BondType.COVALENT_DOUBLE -> 2
            BondType.COVALENT_TRIPLE -> 3
            else -> 1
        }

    private fun used(scene: SceneState, atomId: String) = scene.bondsOf(atomId).sumOf { it.bondType.sticks }

    /** Hydrogens on the atom: the bonds it hasn't used. */
    fun hydrogens(scene: SceneState, atomId: String): Int =
        scene.atom(atomId)?.let { (valence(it.elementId) - used(scene, atomId)).coerceAtLeast(0) } ?: 0

    /** "CH₃", "NH", "O"; a lone oxygen or sulfur is written the usual way round, "H₂O". */
    fun label(scene: SceneState, atomId: String): String {
        val h = hydrogens(scene, atomId)
        val element = scene.atom(atomId)?.elementId.orEmpty()
        val hydrogen = if (h == 0) "" else "H" + subscript(h)
        return if (h == 2 && valence(element) == 2) hydrogen + element else element + hydrogen
    }

    fun bondBetween(scene: SceneState, a: String, b: String): SceneBond? =
        scene.bonds.firstOrNull { (it.atomAId == a && it.atomBId == b) || (it.atomAId == b && it.atomBId == a) }

    /** The atom that has no bond left for joining [a] and [b], or null when they can join. */
    fun fullAtom(scene: SceneState, a: String, b: String): String? = listOf(a, b).firstOrNull { hydrogens(scene, it) == 0 }

    /** Bond types this bond could have, given what else its atoms hold. Always includes its own. */
    fun choices(scene: SceneState, bond: SceneBond): List<BondType> {
        val room = bond.bondType.sticks + minOf(hydrogens(scene, bond.atomAId), hydrogens(scene, bond.atomBId))
        return listOf(BondType.COVALENT_SINGLE, BondType.COVALENT_DOUBLE, BondType.COVALENT_TRIPLE).filter { it.sticks <= room }
    }

    /** A new part's atoms and bonds. A plain element is a part of one atom. */
    fun spawn(part: MoleculePart, atomicNumber: (String) -> Int, newId: () -> String): Pair<List<SceneAtom>, List<SceneBond>> {
        val atoms = part.nodes.mapIndexed { i, e ->
            val n = atomicNumber(e)
            SceneAtom(newId(), e, part.coords[i][0] * PartsLayout.BOND, part.coords[i][1] * PartsLayout.BOND, n, 0, n)
        }
        val types = listOf(BondType.COVALENT_SINGLE, BondType.COVALENT_DOUBLE, BondType.COVALENT_TRIPLE)
        return atoms to part.bonds.map { (a, b, order) -> SceneBond(newId(), atoms[a].id, atoms[b].id, types[order - 1]) }
    }

    fun single(element: String) = MoleculePart(element, element, listOf(element), emptyList(), listOf(listOf(0f, 0f)))

    /** Atom counts in Hill order (C, H, then the alphabet), hydrogens included. Empty for an empty bench. */
    fun formula(scene: SceneState): String = formula(
        scene.atoms.groupingBy { it.elementId }.eachCount() + ("H" to scene.atoms.sumOf { hydrogens(scene, it.id) }),
    )

    fun formula(molecule: Molecule): String = formula(molecule.allowedBondGraph.nodes.groupingBy { it.elementId }.eachCount())

    private fun formula(counts: Map<String, Int>): String =
        (listOf("C", "H") + (counts.keys - setOf("C", "H")).sorted()).filter { (counts[it] ?: 0) > 0 }
            .joinToString("") { it + subscript(counts.getValue(it)) }

    private fun subscript(n: Int) = if (n == 1) "" else n.toString().map { '₀' + (it - '0') }.joinToString("")

    sealed interface Check {
        data object Correct : Check
        data object Empty : Check
        /** Right or wrong, it isn't one molecule yet. */
        data class Separate(val pieces: Int) : Check
        data class WrongFormula(val yours: String, val target: String) : Check
        /** All the heavy atoms are there; only double bonds or rings are off, so the hydrogens don't add up. */
        data class WrongHydrogens(val yours: String, val target: String) : Check
        /** Same atoms, joined differently. */
        data object Isomer : Check
    }

    fun check(scene: SceneState, target: Molecule): Check {
        if (scene.atoms.isEmpty()) return Check.Empty
        val yours = formula(scene)
        val wanted = formula(target)
        val pieces = MoleculeShape.pieces(scene).size
        return when {
            pieces > 1 -> Check.Separate(pieces)
            yours != wanted -> {
                val have = scene.atoms.groupingBy { it.elementId }.eachCount()
                val need = heavyAtoms(target.allowedBondGraph).groupingBy { target.allowedBondGraph.nodes[it].elementId }.eachCount()
                if (have == need) Check.WrongHydrogens(yours, wanted) else Check.WrongFormula(yours, wanted)
            }
            forms(target).any { matches(skeleton(scene), it) } -> Check.Correct
            else -> Check.Isomer
        }
    }

    // --- Comparing structures ---------------------------------------------

    /** Heavy atoms as "element + hydrogens", and the bond order between each bonded pair. */
    private class Skeleton(val labels: List<String>, val links: List<Map<Int, Int>>)

    private fun skeleton(scene: SceneState): Skeleton {
        val index = scene.atoms.withIndex().associate { it.value.id to it.index }
        val links = List(scene.atoms.size) { HashMap<Int, Int>() }
        for (b in scene.bonds) {
            val i = index.getValue(b.atomAId)
            val j = index.getValue(b.atomBId)
            links[i][j] = b.bondType.sticks
            links[j][i] = b.bondType.sticks
        }
        return Skeleton(scene.atoms.map { it.elementId + hydrogens(scene, it.id) }, links)
    }

    private fun skeleton(graph: BondGraph): Skeleton {
        val heavy = heavyAtoms(graph)
        val index = heavy.withIndex().associate { it.value to it.index }
        val hydrogens = IntArray(heavy.size)
        val links = List(heavy.size) { HashMap<Int, Int>() }
        for (e in graph.edges) {
            val i = index[e.from]
            val j = index[e.to]
            when {
                i != null && j != null -> { links[i][j] = e.type.sticks; links[j][i] = e.type.sticks }
                i != null -> hydrogens[i]++
                j != null -> hydrogens[j]++
            }
        }
        return Skeleton(heavy.mapIndexed { i, n -> graph.nodes[n].elementId + hydrogens[i] }, links)
    }

    /** The target as authored, and its other correct drawings. */
    private fun forms(target: Molecule): List<Skeleton> {
        val main = skeleton(target.allowedBondGraph)
        return listOf(main) + target.alternateBonds.map { changes ->
            val links = main.links.map { HashMap(it) }
            for ((a, b, order) in changes) { links[a][b] = order; links[b][a] = order }
            val elements = heavyAtoms(target.allowedBondGraph).map { target.allowedBondGraph.nodes[it].elementId }
            Skeleton(elements.mapIndexed { i, e -> e + (valence(e) - links[i].values.sum()) }, links)
        }
    }

    /**
     * In a benzene ring the double bonds can be drawn in either of two ways
     * and mean the same, so all six bonds count as one kind.
     */
    private fun withBenzeneRings(s: Skeleton): Skeleton {
        val links = s.links.map { HashMap(it) }
        fun walk(path: List<Int>) {
            val last = path.last()
            val wanted = if (path.size % 2 == 1) 1 else 2
            if (path.size == 6) {
                if (s.links[last][path[0]] == wanted) for (i in path.indices) {
                    val a = path[i]
                    val b = path[(i + 1) % 6]
                    links[a][b] = BENZENE
                    links[b][a] = BENZENE
                }
                return
            }
            for ((next, order) in s.links[last]) if (order == wanted && next !in path) walk(path + next)
        }
        for (i in s.labels.indices) walk(listOf(i))
        return Skeleton(s.labels, links)
    }

    private const val BENZENE = 9

    fun heavyAtoms(graph: BondGraph): List<Int> = graph.nodes.indices.filter { graph.nodes[it].elementId != "H" }

    /** The graph's heavy atoms and the bonds between them. Content lists heavy atoms first, so their numbers stay the same. */
    fun withoutHydrogens(graph: BondGraph): BondGraph {
        val heavy = heavyAtoms(graph).size
        return BondGraph(graph.nodes.take(heavy), graph.edges.filter { it.from < heavy && it.to < heavy })
    }

    /** Walks along bonds, so a wrong turn is dropped at the first atom that doesn't fit: fast for large molecules. */
    private fun matches(one: Skeleton, other: Skeleton): Boolean {
        val a = withBenzeneRings(one)
        val b = withBenzeneRings(other)
        val n = a.labels.size
        if (n != b.labels.size || a.labels.sorted() != b.labels.sorted()) return false
        val order = ArrayList<Int>()
        val seen = HashSet<Int>()
        for (start in 0 until n) if (seen.add(start)) {
            order += start
            var i = order.size - 1
            while (i < order.size) { for (next in a.links[order[i]].keys) if (seen.add(next)) order += next; i++ }
        }
        val to = IntArray(n) { -1 }
        val taken = BooleanArray(n)
        fun place(k: Int): Boolean {
            if (k == n) return true
            val x = order[k]
            val known = a.links[x].filterKeys { to[it] >= 0 }
            val options = known.keys.firstOrNull()?.let { b.links[to[it]].keys } ?: (0 until n)
            for (y in options) {
                if (taken[y] || a.labels[x] != b.labels[y] || a.links[x].size != b.links[y].size) continue
                if (known.any { (nb, bondOrder) -> b.links[y][to[nb]] != bondOrder }) continue
                to[x] = y
                taken[y] = true
                if (place(k + 1)) return true
                to[x] = -1
                taken[y] = false
            }
            return false
        }
        return place(0)
    }
}
