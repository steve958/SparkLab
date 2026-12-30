package com.sparklab.engine.game

import com.sparklab.engine.model.SceneState
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Where every atom rests in the reaction chamber. A pure function of the
 * scene and the chamber's size (dp-like units, origin top-left), so undo,
 * restore and rotation always land on the same picture; the UI only
 * animates towards it.
 */
object ChamberLayout {
    /** Least rim-to-rim gap between separate pieces. */
    private const val PIECE_GAP = 14f
    private const val EDGE = 8f

    /**
     * @param live the chamber's visible atoms and bonds ([ReactionChamber.live])
     * @param scattered true while rebuilding: loose atoms spread over a grid. Otherwise molecules sit in rows
     */
    fun place(live: SceneState, scattered: Boolean, width: Float, height: Float, top: Float, radius: (elementId: String) -> Float): Map<String, ScenePoint> {
        if (live.atoms.isEmpty()) return emptyMap()
        val pieces = MoleculeShape.pieces(live)
        val r = live.atoms.associate { it.id to radius(it.elementId) }
        val shapes = pieces.map { MoleculeShape.of(it, live, r::getValue) }
        val usable = height - top

        val homes: Map<String, ScenePoint> = if (scattered) grid(live, width, usable, top) else emptyMap()
        val cx = FloatArray(pieces.size)
        val cy = FloatArray(pieces.size)
        pieces.forEachIndexed { i, ids ->
            if (scattered) {
                cx[i] = ids.map { homes.getValue(it).x }.average().toFloat()
                cy[i] = ids.map { homes.getValue(it).y }.average().toFloat()
            } else {
                // Rows, alternating left and right of the middle.
                cx[i] = width / 2 + if (pieces.size == 1) 0f else if (i % 2 == 0) -width * 0.14f else width * 0.14f
                cy[i] = top + usable * (i + 0.5f) / pieces.size
            }
        }
        settle(pieces, shapes, r, cx, cy, width, height, top)
        return buildMap {
            pieces.forEachIndexed { i, ids -> for (id in ids) shapes[i].getValue(id).let { put(id, ScenePoint(cx[i] + it.x, cy[i] + it.y)) } }
        }
    }

    /** A roomy grid, with neighbouring rows and columns nudged so it looks scattered. */
    private fun grid(s: SceneState, width: Float, usable: Float, top: Float): Map<String, ScenePoint> {
        val n = s.atoms.size
        val cols = if (width > usable * 1.4f) (n + 1) / 2 else if (n <= 4) 2 else 3
        val rows = (n + cols - 1) / cols
        // Coprime stride: atoms that arrived together land apart.
        val stride = generateSequence(cols + 1) { it + 1 }.first { gcd(it, n) == 1 }
        return s.atoms.withIndex().associate { (i, a) ->
            val slot = i * stride % n
            val row = slot / cols
            val inRow = if (row == rows - 1) n - row * cols else cols
            val col = slot % cols
            val dx = (if (row % 2 == 0) -1 else 1) * width / cols * 0.10f
            val dy = (if (col % 2 == 0) -1 else 1) * usable / rows * 0.10f
            a.id to ScenePoint(width * (col + 0.5f) / inRow + dx, top + usable * (row + 0.5f) / rows + dy)
        }
    }

    private tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)

    /** Pushes overlapping pieces apart and keeps all of them inside the chamber. */
    private fun settle(
        pieces: List<List<String>>, shapes: List<Map<String, ScenePoint>>, r: Map<String, Float>,
        cx: FloatArray, cy: FloatArray, width: Float, height: Float, top: Float,
    ) {
        fun keepInside(i: Int) {
            val halfW = pieces[i].maxOf { shapes[i].getValue(it).x + r.getValue(it) } + EDGE
            val halfH = pieces[i].maxOf { shapes[i].getValue(it).y + r.getValue(it) } + EDGE
            cx[i] = if (halfW * 2 > width) width / 2 else cx[i].coerceIn(halfW, width - halfW)
            cy[i] = if (halfH * 2 > height - top) (top + height) / 2 else cy[i].coerceIn(top + halfH, height - halfH)
        }
        pieces.indices.forEach(::keepInside)
        repeat(400) {
            var moved = false
            for (i in pieces.indices) for (j in i + 1 until pieces.size) {
                var worst = 0f
                var nx = 0f
                var ny = 0f
                for (a in pieces[i]) for (b in pieces[j]) {
                    val pa = shapes[i].getValue(a)
                    val pb = shapes[j].getValue(b)
                    val dx = cx[j] + pb.x - cx[i] - pa.x
                    val dy = cy[j] + pb.y - cy[i] - pa.y
                    val d = hypot(dx, dy)
                    val overlap = r.getValue(a) + r.getValue(b) + PIECE_GAP - d
                    if (overlap > worst) {
                        worst = overlap
                        // Same spot: separate along a fixed, pair-specific direction.
                        nx = if (d > 0.01f) dx / d else cos(i + j.toFloat())
                        ny = if (d > 0.01f) dy / d else sin(i + j.toFloat())
                    }
                }
                if (worst > 0.5f) {
                    moved = true
                    cx[i] -= nx * worst / 2; cy[i] -= ny * worst / 2
                    cx[j] += nx * worst / 2; cy[j] += ny * worst / 2
                    keepInside(i); keepInside(j)
                }
            }
            if (!moved) return
        }
    }
}
