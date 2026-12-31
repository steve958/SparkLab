package com.sparklab.engine.game

import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.SceneState
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Drawing rules for the advanced missions: equal bond lengths, zigzag
 * chains and regular rings, like a printed structure. [MoleculeShape] can't
 * be used: it draws hydrogens and rebuilds rings from scratch.
 *
 * Atoms keep the shape of their own piece in the scene; [arrange] decides
 * where each piece goes on the screen.
 */
object PartsLayout {
    const val BOND = 64f
    const val ATOM_RADIUS = 22f
    private const val PIECE_GAP = 30f

    /** Pieces larger than this keep the shape they were built in. */
    private const val BIG = 30

    /**
     * New positions after [aId] and [bId] were joined; [scene] already holds
     * the bond. Only moved atoms are listed. [straight] keeps atoms that now
     * have two neighbours in line with them, the way sugar chains are drawn.
     */
    fun join(scene: SceneState, aId: String, bId: String, straight: Boolean = false): Map<String, ScenePoint> {
        val bond = PartsBuilder.bondBetween(scene, aId, bId) ?: return emptyMap()
        val before = scene.copy(bonds = scene.bonds - bond)
        val at = scene.atoms.associate { it.id to ScenePoint(it.x, it.y) }.toMutableMap()
        val pieceA = MoleculeShape.pieceOf(before, aId)
        if (bId in pieceA) return relax(scene, pieceA, at) // this bond closes a ring
        val pieceB = MoleculeShape.pieceOf(before, bId)
        // The larger piece stays put.
        val placed = if (pieceB.size > pieceA.size) place(before, pieceB, pieceA, bId, aId, at, straight) else place(before, pieceA, pieceB, aId, bId, at, straight)
        at += placed
        val all = pieceA + pieceB
        // A ready-made big ring is already drawn well; settling would bend it.
        return if (all.size <= BIG && tooClose(scene, all, at)) relax(scene, all, at) else placed
    }

    /** Turns and slides [moving] so its atom [b] lands one bond away from [a], in the roomiest free direction. */
    private fun place(scene: SceneState, fixed: List<String>, moving: List<String>, a: String, b: String, at: Map<String, ScenePoint>, straight: Boolean): Map<String, ScenePoint> {
        val origin = at.getValue(b)
        var best = emptyMap<String, ScenePoint>()
        var bestScore = Float.MAX_VALUE
        // Around a big ring the neighbours are fixed, so a new group may lean a little to find room.
        val lean = if (fixed.size > BIG) listOf(0f, 0.25f, -0.25f, 0.5f, -0.5f) else listOf(0f)
        for (out in freeDirections(scene, a, at, straight).flatMap { d -> lean.map { d + it } }) {
            val target = at.getValue(a) + polar(out, BOND)
            for (flip in listOf(1f, -1f)) {
                val local = moving.associateWith { val p = at.getValue(it) - origin; ScenePoint(p.x, p.y * flip) }
                for (back in freeDirections(scene, b, at, straight).map { it * flip }) {
                    val turn = out + PI.toFloat() - back
                    val put = local.mapValues { (_, p) -> target + ScenePoint(p.x * cos(turn) - p.y * sin(turn), p.x * sin(turn) + p.y * cos(turn)) }
                    var score = 0f
                    for (x in fixed) for ((y, p) in put) {
                        if (x == a && y == b) continue
                        val d = distance(at.getValue(x), p)
                        val close = (1.6f * BOND - d).coerceAtLeast(0f) / BOND
                        score += close * close * 100f + BOND / d.coerceAtLeast(1f)
                    }
                    if (score < bestScore - 0.01f) {
                        bestScore = score
                        best = put
                    }
                }
            }
        }
        return best
    }

    /** Where a new bond could leave the atom: 120° from a single neighbour (180° past a triple bond), else the widest gaps. */
    private fun freeDirections(scene: SceneState, id: String, at: Map<String, ScenePoint>, straight: Boolean): List<Float> {
        val bonds = scene.bondsOf(id)
        val angles = bonds.map { angle(at.getValue(id), at.getValue(if (it.atomAId == id) it.atomBId else it.atomAId)) }.sorted()
        val third = 2f * PI.toFloat() / 3f
        return when {
            angles.isEmpty() -> listOf(-PI.toFloat() / 6f, PI.toFloat() / 6f)
            angles.size == 1 && (straight || bonds[0].bondType == BondType.COVALENT_TRIPLE) -> listOf(angles[0] + PI.toFloat())
            angles.size == 1 -> listOf(angles[0] + third, angles[0] - third)
            else -> {
                val gaps = angles.indices.map { i ->
                    val next = if (i == angles.lastIndex) angles[0] + 2f * PI.toFloat() else angles[i + 1]
                    (next - angles[i]) to (angles[i] + next) / 2f
                }
                val widest = gaps.maxOf { it.first }
                gaps.filter { it.first > widest - 0.1f }.map { it.second }
            }
        }
    }

    // --- Rings and crowded molecules ----------------------------------------

    private class Pull(val a: Int, val b: Int, val length: Float, val strength: Float)

    /**
     * Settles a whole piece: bonds take their length, neighbours of an atom
     * the distance that makes regular rings and 120° chains, everything else
     * keeps apart. Tries a few fixed starting points and keeps the calmest
     * result, so the same moves always give the same picture.
     */
    private fun relax(scene: SceneState, ids: List<String>, at: Map<String, ScenePoint>): Map<String, ScenePoint> {
        val n = ids.size
        val index = ids.withIndex().associate { it.value to it.index }
        val links = List(n) { HashSet<Int>() }
        val edges = scene.bonds.mapNotNull { b ->
            val i = index[b.atomAId] ?: return@mapNotNull null
            val j = index[b.atomBId] ?: return@mapNotNull null
            links[i] += j
            links[j] += i
            i to j
        }
        val pulls = HashMap<Pair<Int, Int>, Pull>()
        for ((i, j) in edges) pulls[minOf(i, j) to maxOf(i, j)] = Pull(i, j, BOND, 1f)
        for (c in 0 until n) for (i in links[c]) for (j in links[c]) {
            if (i >= j || (i to j) in pulls) continue
            val ring = stepsAvoiding(links, i, j, c) + 2
            pulls[i to j] = if (ring <= 7) Pull(i, j, 2f * BOND * cos(PI.toFloat() / ring), 0.6f) else Pull(i, j, sqrt(3f) * BOND, 0.12f)
        }

        var best = FloatArray(0) to FloatArray(0)
        var bestStress = Float.MAX_VALUE
        for (attempt in 0 until 12) {
            val x = FloatArray(n) { at.getValue(ids[it]).x + cos(it * 2.4f + attempt) * BOND * 0.35f * attempt }
            val y = FloatArray(n) { at.getValue(ids[it]).y + sin(it * 3.7f + attempt * 2f) * BOND * 0.35f * attempt }
            settle(x, y, pulls)
            val stress = stress(x, y, pulls, edges)
            if (stress < bestStress - 0.01f) {
                bestStress = stress
                best = x to y
            }
            if (bestStress < 0.25f) break
        }
        // Keep the picture where it was.
        val dx = ids.map { at.getValue(it).x }.average().toFloat() - best.first.average().toFloat()
        val dy = ids.map { at.getValue(it).y }.average().toFloat() - best.second.average().toFloat()
        return ids.withIndex().associate { (i, id) -> id to ScenePoint(best.first[i] + dx, best.second[i] + dy) }
    }

    private fun settle(x: FloatArray, y: FloatArray, pulls: Map<Pair<Int, Int>, Pull>) {
        fun push(a: Int, b: Int, want: Float, strength: Float) {
            val dx = x[b] - x[a]
            val dy = y[b] - y[a]
            val d = hypot(dx, dy).coerceAtLeast(0.01f)
            val move = (want - d) * strength / 2f / d
            x[a] -= dx * move; y[a] -= dy * move
            x[b] += dx * move; y[b] += dy * move
        }
        val rounds = 500
        repeat(rounds) { round ->
            // At first atoms may slip past each other; then they keep their distance.
            val apart = 0.3f * (round / (rounds * 0.5f)).coerceAtMost(1f)
            for (i in x.indices) for (j in i + 1 until x.size) {
                if ((i to j) !in pulls && hypot(x[j] - x[i], y[j] - y[i]) < APART) push(i, j, APART, apart)
            }
            for (p in pulls.values) push(p.a, p.b, p.length, p.strength * 0.8f)
        }
        // Finish on the parts that must look exact.
        repeat(120) { for (p in pulls.values) if (p.strength > 0.5f) push(p.a, p.b, p.length, p.strength * 0.5f) }
    }

    private fun stress(x: FloatArray, y: FloatArray, pulls: Map<Pair<Int, Int>, Pull>, edges: List<Pair<Int, Int>>): Float {
        var total = 0f
        for (i in x.indices) for (j in i + 1 until x.size) {
            val d = hypot(x[j] - x[i], y[j] - y[i])
            val pull = pulls[i to j]
            val off = (if (pull != null) d - pull.length else (APART - d).coerceAtLeast(0f)) / BOND
            total += off * off * (pull?.strength ?: 1f)
        }
        fun side(a: Int, b: Int, c: Int) = (x[b] - x[a]) * (y[c] - y[a]) - (y[b] - y[a]) * (x[c] - x[a])
        for (i in edges.indices) for (j in i + 1 until edges.size) {
            val (a, b) = edges[i]
            val (c, d) = edges[j]
            if (a == c || a == d || b == c || b == d) continue
            if (side(a, b, c) * side(a, b, d) < 0f && side(c, d, a) * side(c, d, b) < 0f) total += 5f // crossing bonds
        }
        return total
    }

    private const val APART = 1.45f * BOND

    private fun stepsAvoiding(links: List<Set<Int>>, from: Int, to: Int, avoid: Int): Int {
        val steps = hashMapOf(from to 0)
        val queue = ArrayDeque(listOf(from))
        while (queue.isNotEmpty()) {
            val i = queue.removeFirst()
            if (i == to) return steps.getValue(i)
            for (j in links[i]) if (j != avoid && j !in steps) { steps[j] = steps.getValue(i) + 1; queue += j }
        }
        return 1000
    }

    private fun tooClose(scene: SceneState, ids: List<String>, at: Map<String, ScenePoint>): Boolean = ids.indices.any { i ->
        (i + 1 until ids.size).any { j -> distance(at.getValue(ids[i]), at.getValue(ids[j])) < 0.9f * BOND && PartsBuilder.bondBetween(scene, ids[i], ids[j]) == null }
    }

    // --- On the screen --------------------------------------------------------

    /** Screen positions for every atom, and the scale that makes them all fit. */
    class Arranged(val at: Map<String, ScenePoint>, val scale: Float)

    /** Sets the pieces out in rows, using the split that lets them be drawn largest, centred in [width] × [height]. */
    fun arrange(scene: SceneState, width: Float, height: Float, maxScale: Float): Arranged {
        val upright = arrangeUpright(scene, width, height, maxScale)
        if (scene.atoms.size < LONG) return upright
        // A long chain gets a quarter turn when that shows it clearly larger.
        val turned = arrangeUpright(scene.copy(atoms = scene.atoms.map { it.copy(x = -it.y, y = it.x) }), width, height, maxScale)
        return if (turned.scale > upright.scale * 1.15f) turned else upright
    }

    private const val LONG = 20

    private fun arrangeUpright(scene: SceneState, width: Float, height: Float, maxScale: Float): Arranged {
        if (scene.atoms.isEmpty() || width <= 0f || height <= 0f) return Arranged(emptyMap(), maxScale)
        class Box(val ids: List<String>) {
            private val atoms = ids.map { scene.atom(it)!! }
            val left = atoms.minOf { it.x } - ATOM_RADIUS
            val top = atoms.minOf { it.y } - ATOM_RADIUS
            val w = atoms.maxOf { it.x } + ATOM_RADIUS - left
            val h = atoms.maxOf { it.y } + ATOM_RADIUS - top
        }
        val boxes = MoleculeShape.pieces(scene).map(::Box)
        fun rowsFor(limit: Float): List<List<Box>> {
            val rows = mutableListOf(mutableListOf<Box>())
            var used = 0f
            for (b in boxes) {
                if (rows.last().isNotEmpty() && used + b.w > limit) { rows += mutableListOf<Box>(); used = 0f }
                rows.last() += b
                used += b.w + PIECE_GAP
            }
            return rows
        }
        fun rowWidth(row: List<Box>) = row.map { it.w }.sum() + PIECE_GAP * (row.size - 1)
        fun rowsHeight(rows: List<List<Box>>) = rows.map { r -> r.maxOf { it.h } }.sum() + PIECE_GAP * (rows.size - 1)
        fun scaleOf(rows: List<List<Box>>) = minOf(width / rows.maxOf(::rowWidth), height / rowsHeight(rows), maxScale)
        val total = rowWidth(boxes)
        val rows = (1..boxes.size).map { rowsFor(maxOf(total / it, boxes.maxOf(Box::w)) + 1f) }.maxBy(::scaleOf)
        val scale = scaleOf(rows)

        val at = HashMap<String, ScenePoint>()
        var y = (height / scale - rowsHeight(rows)) / 2f
        for (row in rows) {
            val rowHeight = row.maxOf { it.h }
            var x = (width / scale - rowWidth(row)) / 2f
            for (b in row) {
                for (id in b.ids) scene.atom(id)!!.let { at[id] = ScenePoint(it.x - b.left + x, it.y - b.top + y + (rowHeight - b.h) / 2f) }
                x += b.w + PIECE_GAP
            }
            y += rowHeight + PIECE_GAP
        }
        return Arranged(at, scale)
    }

    private fun angle(from: ScenePoint, to: ScenePoint) = atan2(to.y - from.y, to.x - from.x)
    private fun polar(angle: Float, length: Float) = ScenePoint(cos(angle) * length, sin(angle) * length)
    private fun distance(a: ScenePoint, b: ScenePoint) = hypot(a.x - b.x, a.y - b.y)
}
