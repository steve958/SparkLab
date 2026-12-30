package com.sparklab.engine.game

import com.sparklab.engine.model.BondGraph
import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.SceneAtom
import com.sparklab.engine.model.SceneBond
import com.sparklab.engine.model.SceneState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class ScenePoint(val x: Float, val y: Float) {
    operator fun plus(o: ScenePoint) = ScenePoint(x + o.x, y + o.y)
    operator fun minus(o: ScenePoint) = ScenePoint(x - o.x, y - o.y)
}

/**
 * Textbook-like flat shapes for bonded atoms: bent water, straight CO₂,
 * evenly spread ammonia and methane, zigzag chains. Used wherever the app
 * draws a molecule: the canvas and sandbox ([SceneTidy]), the reaction
 * chamber ([ChamberLayout]) and the molecule pictures.
 */
object MoleculeShape {
    /** Rim-to-rim gap between bonded atoms: enough bond showing to see single from double, and to tap. */
    const val BOND_GAP = 16f

    /** Least rim-to-rim gap between atoms that aren't bonded to each other. */
    private const val LOOSE_GAP = 6f

    /** With two neighbours these bend (H₂O, H₂S, NO₂); everything else is straight (CO₂, NaCl chains). */
    private val BENT = setOf("O", "S", "Se", "Te", "N", "P")

    /** Groups of connected atoms (single atoms too), in scene order. */
    fun pieces(s: SceneState): List<List<String>> {
        val seen = HashSet<String>()
        return s.atoms.mapNotNull { a ->
            if (!seen.add(a.id)) return@mapNotNull null
            val out = mutableListOf(a.id)
            var i = 0
            while (i < out.size) {
                for (b in s.bondsOf(out[i])) {
                    val n = if (b.atomAId == out[i]) b.atomBId else b.atomAId
                    if (seen.add(n)) out += n
                }
                i++
            }
            out
        }
    }

    /** The atoms connected to [atomId], itself included. */
    fun pieceOf(s: SceneState, atomId: String): List<String> = pieces(s).firstOrNull { atomId in it }.orEmpty()

    /**
     * Shape of the piece [ids], centred on its bounding box at 0, 0.
     * [current] = where the atoms are now: neighbours then take the free
     * direction closest to their own, so little moves and nothing swaps sides.
     */
    fun of(
        ids: List<String>, s: SceneState, radius: (atomId: String) -> Float,
        gap: Float = BOND_GAP, current: Map<String, ScenePoint>? = null,
    ): Map<String, ScenePoint> {
        val r = ids.associateWith(radius)
        val element = s.atoms.associate { it.id to it.elementId }
        val links = ids.associateWith { id -> s.bondsOf(id).map { (if (it.atomAId == id) it.atomBId else it.atomAId) to it.bondType } }
        val out = LinkedHashMap<String, ScenePoint>()

        fun put(id: String, at: ScenePoint, incoming: Float?) {
            out[id] = at
            val next = links.getValue(id).map { it.first }.filter { it !in out }
            if (next.isEmpty()) return
            val bent = element[id] in BENT && links.getValue(id).none { it.second == BondType.IONIC }
            val slots: List<Float> = if (incoming == null) when (next.size) {
                1 -> listOf(0f, 180f)
                2 -> if (bent) listOf(142f, 38f) else listOf(180f, 0f)
                3 -> listOf(210f, 330f, 90f)
                else -> List(next.size) { 45f + 360f * it / next.size }
            } else when (next.size) {
                1 -> if (bent) listOf(incoming - 76f, incoming + 76f) else listOf(incoming)
                else -> List(next.size) { incoming - 60f + 120f * it / (next.size - 1) }
            }
            for ((n, angle) in assign(id, next, slots, current)) {
                if (n in out) continue // reached another way round a ring
                val len = r.getValue(id) + r.getValue(n) + gap
                val a = angle * PI.toFloat() / 180f
                put(n, ScenePoint(at.x + cos(a) * len, at.y + sin(a) * len), angle)
            }
        }
        put(ids.maxBy { links.getValue(it).size }, ScenePoint(0f, 0f), null)

        val bonds = s.bonds.filter { it.atomAId in r && it.atomBId in r }
        val ring = bonds.size >= ids.size
        // A ring can't be drawn as a tree; start from where the player put it, if known.
        if (ring && current != null) for (id in ids) out[id] = current.getValue(id)
        if (ring || crowded(ids, bonds, out, r)) relax(ids, bonds, out, r, gap)
        return centred(ids, out, r)
    }

    /** The shape of a molecule from the content files, node by node. */
    fun of(graph: BondGraph, radius: (elementId: String) -> Float, gap: Float = BOND_GAP): List<ScenePoint> {
        val scene = SceneState(
            graph.nodes.mapIndexed { i, n -> SceneAtom("$i", n.elementId, 0f, 0f, 0, 0, 0) },
            graph.edges.mapIndexed { i, e -> SceneBond("$i", "${e.from}", "${e.to}", e.type) },
        )
        val placed = pieces(scene).flatMap { of(it, scene, { id -> radius(graph.nodes[id.toInt()].elementId) }, gap).toList() }.toMap()
        return graph.nodes.indices.map { placed.getValue("$it") }
    }

    /** Pairs each neighbour with a direction: in order, or nearest to where it already is. */
    private fun assign(id: String, next: List<String>, slots: List<Float>, current: Map<String, ScenePoint>?): List<Pair<String, Float>> {
        if (current == null) return next.zip(slots)
        val from = current.getValue(id)
        val pairs = next.flatMap { n ->
            val d = current.getValue(n) - from
            val now = atan2(d.y, d.x) * 180f / PI.toFloat()
            slots.map { slot -> Triple(n, slot, abs(((slot - now) % 360f + 540f) % 360f - 180f)) }
        }.sortedBy { it.third }
        val chosen = LinkedHashMap<String, Float>()
        for ((n, slot, _) in pairs) if (n !in chosen && slot !in chosen.values) chosen[n] = slot
        return chosen.toList()
    }

    private fun bonded(bonds: List<SceneBond>): Set<Pair<String, String>> =
        bonds.flatMapTo(HashSet()) { listOf(it.atomAId to it.atomBId, it.atomBId to it.atomAId) }

    private fun crowded(ids: List<String>, bonds: List<SceneBond>, at: Map<String, ScenePoint>, r: Map<String, Float>): Boolean {
        val linked = bonded(bonds)
        return ids.indices.any { i ->
            (i + 1 until ids.size).any { j ->
                val a = ids[i]
                val b = ids[j]
                (a to b) !in linked && (at.getValue(a) - at.getValue(b)).let { hypot(it.x, it.y) } < r.getValue(a) + r.getValue(b) + LOOSE_GAP
            }
        }
    }

    /**
     * Springs for the shapes the simple rules can't draw (rings, big
     * branched molecules): bonds pull to their length, every other pair
     * pushes apart. Fixed steps and no randomness, so it always gives the
     * same picture.
     */
    private fun relax(ids: List<String>, bonds: List<SceneBond>, at: MutableMap<String, ScenePoint>, r: Map<String, Float>, gap: Float) {
        val n = ids.size
        val index = ids.withIndex().associate { it.value to it.index }
        // A tiny fixed offset per atom, so atoms on the same spot or line can separate.
        val x = FloatArray(n) { at.getValue(ids[it]).x + cos(it * 2.4f) }
        val y = FloatArray(n) { at.getValue(ids[it]).y + sin(it * 2.4f) }
        val rr = FloatArray(n) { r.getValue(ids[it]) }
        val links = bonds.map { index.getValue(it.atomAId) to index.getValue(it.atomBId) }
        val linked = HashSet<Int>().apply { for ((a, b) in links) { add(a * n + b); add(b * n + a) } }

        fun push(a: Int, b: Int, want: Float, strength: Float) {
            val dx = x[b] - x[a]
            val dy = y[b] - y[a]
            val d = hypot(dx, dy).coerceAtLeast(0.01f)
            val move = (want - d) * strength / 2 / d
            x[a] -= dx * move; y[a] -= dy * move
            x[b] += dx * move; y[b] += dy * move
        }

        val rounds = 600
        repeat(rounds) { round ->
            // First unfold (wide personal space, open angles), then settle to the exact lengths.
            val open = 1f - (round / (rounds * 0.7f)).coerceAtMost(1f)
            for (a in 0 until n) for (b in a + 1 until n) {
                if (a * n + b in linked) continue
                val want = rr[a] + rr[b] + LOOSE_GAP + 1f + 70f * open
                if (hypot(x[b] - x[a], y[b] - y[a]) < want) push(a, b, want, if (open > 0f) 0.25f else 0.6f)
            }
            for ((a, b) in links) push(a, b, rr[a] + rr[b] + gap, 0.8f)
        }
        ids.forEachIndexed { i, id -> at[id] = ScenePoint(x[i], y[i]) }
    }

    private fun centred(ids: List<String>, at: Map<String, ScenePoint>, r: Map<String, Float>): Map<String, ScenePoint> {
        val mid = ScenePoint(
            (ids.minOf { at.getValue(it).x - r.getValue(it) } + ids.maxOf { at.getValue(it).x + r.getValue(it) }) / 2,
            (ids.minOf { at.getValue(it).y - r.getValue(it) } + ids.maxOf { at.getValue(it).y + r.getValue(it) }) / 2,
        )
        return ids.associateWith { at.getValue(it) - mid }
    }
}
