package com.sparklab.engine.chem

import com.sparklab.engine.model.BondGraph
import com.sparklab.engine.model.Molecule
import com.sparklab.engine.model.SceneAtom
import com.sparklab.engine.model.SceneBond

/**
 * Molecule-graph matching shared by the molecule and reaction validators.
 * On the web this code exists twice (molecule.ts and a copy in reaction.ts,
 * "duplicated to avoid circular dependency"); here it lives once.
 *
 * Matching compares topology and elements only. Bond types are ignored,
 * exactly as on the web: an O–O single still "matches" O₂. Bond types are
 * enforced earlier, when bonds are created (validateBond).
 */
object GraphMatcher {

    /** A scene (sub)graph: element symbol per node, undirected edges by node index. */
    data class SceneGraph(val nodes: List<String>, val edges: List<Pair<Int, Int>>)

    fun buildSceneGraph(atoms: List<SceneAtom>, bonds: List<SceneBond>): SceneGraph {
        val index = HashMap<String, Int>(atoms.size)
        atoms.forEachIndexed { i, a -> index[a.id] = i }
        val edges = bonds.mapNotNull { b ->
            val from = index[b.atomAId] ?: return@mapNotNull null
            val to = index[b.atomBId] ?: return@mapNotNull null
            from to to
        }
        return SceneGraph(atoms.map { it.elementId }, edges)
    }

    /**
     * Connected components as lists of atom ids. Components come out in
     * atom order (like the web's Set iteration), which fixes the order of
     * matched molecule ids in validation results.
     */
    fun findConnectedComponents(atoms: List<SceneAtom>, bonds: List<SceneBond>): List<List<String>> {
        val ids = LinkedHashSet<String>(atoms.map { it.id })
        val adjacency = LinkedHashMap<String, LinkedHashSet<String>>()
        for (id in ids) adjacency[id] = LinkedHashSet()
        for (b in bonds) {
            if (b.atomAId in ids && b.atomBId in ids) {
                adjacency.getValue(b.atomAId) += b.atomBId
                adjacency.getValue(b.atomBId) += b.atomAId
            }
        }
        val visited = HashSet<String>()
        val components = mutableListOf<List<String>>()
        for (id in ids) {
            if (!visited.add(id)) continue
            val component = mutableListOf<String>()
            val stack = ArrayDeque(listOf(id))
            while (stack.isNotEmpty()) {
                val current = stack.removeLast()
                component += current
                for (n in adjacency.getValue(current)) {
                    if (visited.add(n)) stack.addLast(n)
                }
            }
            components += component
        }
        return components
    }

    fun isConnected(graph: SceneGraph): Boolean {
        val n = graph.nodes.size
        if (n == 0) return false
        if (n == 1) return true
        val adjacency = List(n) { mutableSetOf<Int>() }
        for ((a, b) in graph.edges) {
            adjacency[a] += b
            adjacency[b] += a
        }
        val visited = BooleanArray(n)
        val queue = ArrayDeque(listOf(0))
        visited[0] = true
        var count = 1
        while (queue.isNotEmpty()) {
            for (next in adjacency[queue.removeFirst()]) {
                if (!visited[next]) {
                    visited[next] = true
                    count++
                    queue.addLast(next)
                }
            }
        }
        return count == n
    }

    /** Quick rejects (node/edge/element counts), then an isomorphism search. */
    fun isGraphMatch(scene: SceneGraph, target: BondGraph): Boolean {
        if (scene.nodes.size != target.nodes.size) return false
        if (scene.edges.size != target.edges.size) return false
        val sceneCounts = scene.nodes.groupingBy { it }.eachCount()
        val targetCounts = target.nodes.groupingBy { it.elementId }.eachCount()
        if (sceneCounts != targetCounts) return false
        return isIsomorphic(scene, target)
    }

    /**
     * Backtracking search pruned by (element, degree), the same algorithm as
     * the web. Ethane drops from 8! to 2!·6! candidate mappings, so
     * molecules of 12–15 atoms stay fast.
     */
    fun isIsomorphic(scene: SceneGraph, target: BondGraph): Boolean {
        val n = scene.nodes.size
        if (n == 0) return true
        if (n != target.nodes.size) return false

        val sceneDegrees = degrees(n, scene.edges)
        val targetDegrees = degrees(n, target.edges.map { it.from to it.to })
        val targetEdges = target.edges.mapTo(HashSet()) { minOf(it.from, it.to) to maxOf(it.from, it.to) }

        val perm = IntArray(n) // target position -> scene node
        val used = BooleanArray(n)

        fun tryAt(i: Int): Boolean {
            if (i == n) {
                val sceneToTarget = IntArray(n)
                for (j in 0 until n) sceneToTarget[perm[j]] = j
                return scene.edges.all { (a, b) ->
                    val ta = sceneToTarget[a]
                    val tb = sceneToTarget[b]
                    (minOf(ta, tb) to maxOf(ta, tb)) in targetEdges
                }
            }
            val element = target.nodes[i].elementId
            val degree = targetDegrees[i]
            for (j in 0 until n) {
                if (used[j] || scene.nodes[j] != element || sceneDegrees[j] != degree) continue
                used[j] = true
                perm[i] = j
                if (tryAt(i + 1)) return true
                used[j] = false
            }
            return false
        }

        return tryAt(0)
    }

    /** The first known molecule (in content order) that the component matches, or null. */
    fun matchComponentToMolecule(
        componentAtomIds: List<String>,
        atoms: List<SceneAtom>,
        bonds: List<SceneBond>,
        molecules: List<Molecule>,
    ): String? {
        val ids = componentAtomIds.toHashSet()
        val graph = buildSceneGraph(
            atoms.filter { it.id in ids },
            bonds.filter { it.atomAId in ids && it.atomBId in ids },
        )
        return molecules.firstOrNull { isGraphMatch(graph, it.allowedBondGraph) }?.moleculeId
    }

    private fun degrees(n: Int, edges: List<Pair<Int, Int>>): IntArray {
        val deg = IntArray(n)
        for ((a, b) in edges) {
            deg[a]++
            deg[b]++
        }
        return deg
    }
}
