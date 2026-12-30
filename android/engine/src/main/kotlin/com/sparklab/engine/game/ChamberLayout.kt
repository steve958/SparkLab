package com.sparklab.engine.game

import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.Molecule
import com.sparklab.engine.model.SceneAtom
import com.sparklab.engine.model.SceneBond
import com.sparklab.engine.model.SceneState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class ChamberPoint(val x: Float, val y: Float)

/**
 * Where every atom rests in the reaction chamber. A pure function of the
 * scene and the chamber's size (dp-like units, origin top-left), so undo,
 * restore and rotation always land on the same picture; the UI only
 * animates towards it.
 */
object ChamberLayout {
    /** Rim-to-rim gap between bonded atoms, and the least gap between separate pieces. */
    private const val BOND_GAP = 11f
    private const val PIECE_GAP = 14f
    private const val EDGE = 8f

    /**
     * @param live the chamber's visible atoms and bonds ([ReactionChamber.live])
     * @param scattered true while rebuilding: loose atoms spread over a grid. Otherwise molecules sit in rows
     */
    fun place(live: SceneState, scattered: Boolean, width: Float, height: Float, top: Float, radius: (elementId: String) -> Float): Map<String, ChamberPoint> {
        if (live.atoms.isEmpty()) return emptyMap()
        val pieces = pieces(live)
        val r = live.atoms.associate { it.id to radius(it.elementId) }
        val shapes = pieces.map { shape(it, live, r) }
        val usable = height - top

        val homes: Map<String, ChamberPoint> = if (scattered) grid(live, width, usable, top) else emptyMap()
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
            pieces.forEachIndexed { i, ids -> for (id in ids) shapes[i].getValue(id).let { put(id, ChamberPoint(cx[i] + it.x, cy[i] + it.y)) } }
        }
    }

    /** One molecule on its own (cards, shelf), node by node, centred on 0, 0: the same shape it has in the chamber. */
    fun shapeOf(molecule: Molecule, radius: (elementId: String) -> Float): List<ChamberPoint> {
        val g = molecule.allowedBondGraph
        val scene = SceneState(
            g.nodes.mapIndexed { i, n -> SceneAtom("$i", n.elementId, 0f, 0f, 0, 0, 0) },
            g.edges.mapIndexed { i, e -> SceneBond("$i", "${e.from}", "${e.to}", e.type) },
        )
        val shape = shape(scene.atoms.map { it.id }, scene, scene.atoms.associate { it.id to radius(it.elementId) })
        return g.nodes.indices.map { shape.getValue("$it") }
    }

    /** Connected atoms, in scene order. */
    private fun pieces(s: SceneState): List<List<String>> {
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

    /** A roomy grid, with neighbouring rows and columns nudged so it looks scattered. */
    private fun grid(s: SceneState, width: Float, usable: Float, top: Float): Map<String, ChamberPoint> {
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
            a.id to ChamberPoint(width * (col + 0.5f) / inRow + dx, top + usable * (row + 0.5f) / rows + dy)
        }
    }

    private tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)

    /** Textbook-like flat shape of one piece, centred on its bounding box. */
    private fun shape(ids: List<String>, s: SceneState, r: Map<String, Float>): Map<String, ChamberPoint> {
        val element = s.atoms.associate { it.id to it.elementId }
        fun links(id: String) = s.bondsOf(id).map { (if (it.atomAId == id) it.atomBId else it.atomAId) to it.bondType }
        val out = HashMap<String, ChamberPoint>()

        fun put(id: String, at: ChamberPoint, incoming: Float?) {
            out[id] = at
            val next = links(id).filter { it.first !in out }
            // Oxygen's two single bonds bend (water); other pairs are straight (CO₂, Na–O–H).
            val bent = element[id] == "O" && links(id).none { it.second == BondType.IONIC }
            val angles: List<Float> = if (incoming == null) when (next.size) {
                1 -> listOf(0f)
                2 -> if (bent) listOf(142f, 38f) else listOf(180f, 0f)
                3 -> listOf(210f, 330f, 90f)
                else -> List(next.size) { 45f + 360f * it / next.size }
            } else when (next.size) {
                1 -> listOf(if (bent) incoming - 76f else incoming)
                else -> List(next.size) { incoming - 60f + 120f * it / (next.size - 1).coerceAtLeast(1) }
            }
            next.forEachIndexed { i, (n, _) ->
                if (n in out) return@forEachIndexed
                val len = r.getValue(id) + r.getValue(n) + BOND_GAP
                val a = angles[i] * PI.toFloat() / 180f
                put(n, ChamberPoint(at.x + cos(a) * len, at.y + sin(a) * len), angles[i])
            }
        }
        put(ids.maxBy { links(it).size }, ChamberPoint(0f, 0f), null)

        val midX = (ids.minOf { out.getValue(it).x - r.getValue(it) } + ids.maxOf { out.getValue(it).x + r.getValue(it) }) / 2
        val midY = (ids.minOf { out.getValue(it).y - r.getValue(it) } + ids.maxOf { out.getValue(it).y + r.getValue(it) }) / 2
        return out.mapValues { (_, p) -> ChamberPoint(p.x - midX, p.y - midY) }
    }

    /** Pushes overlapping pieces apart and keeps all of them inside the chamber. */
    private fun settle(
        pieces: List<List<String>>, shapes: List<Map<String, ChamberPoint>>, r: Map<String, Float>,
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
