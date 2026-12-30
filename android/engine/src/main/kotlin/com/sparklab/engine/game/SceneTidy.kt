package com.sparklab.engine.game

import com.sparklab.engine.model.SceneState
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Keeps molecules on the free canvas (missions and sandbox) in their proper
 * shape ([MoleculeShape]). An edit and the moves it causes are one undo
 * step. Android only: the web leaves atoms where they were dropped.
 */
object SceneTidy {
    private const val PIECE_GAP = 14f

    /** Runs [commands], then reshapes every piece holding one of [touched] and clears room around them. */
    fun edit(history: SceneHistory, commands: List<SceneCommand>, touched: Collection<String>, radius: (elementId: String) -> Float): SceneHistory {
        val after = commands.fold(history.scene) { s, c -> c.apply(s) }
        val r = after.atoms.associate { it.id to radius(it.elementId) }
        val at = after.atoms.associate { it.id to ScenePoint(it.x, it.y) }.toMutableMap()
        val pieces = MoleculeShape.pieces(after)
        val anchors = pieces.filter { ids -> ids.any { it in touched } }
        for (ids in anchors) {
            if (ids.size < 2) continue
            val shape = MoleculeShape.of(ids, after, r::getValue, current = at.toMap())
            val centre = ScenePoint(ids.map { at.getValue(it).x }.average().toFloat(), ids.map { at.getValue(it).y }.average().toFloat())
            val shapeCentre = ScenePoint(shape.values.map { it.x }.average().toFloat(), shape.values.map { it.y }.average().toFloat())
            for (id in ids) at[id] = centre + shape.getValue(id) - shapeCentre
        }
        clearRoom(pieces, anchors, at, r)
        return execute(history, after, commands, at)
    }

    /** A drag: the whole molecule follows the atom; anything it lands on makes way. */
    fun move(history: SceneHistory, atomId: String, x: Float, y: Float, radius: (elementId: String) -> Float): SceneHistory {
        val scene = history.scene
        val atom = scene.atom(atomId) ?: return history
        val by = ScenePoint(x - atom.x, y - atom.y)
        val pieces = MoleculeShape.pieces(scene)
        val moved = pieces.first { atomId in it }
        val at = scene.atoms.associate { it.id to ScenePoint(it.x, it.y) }.toMutableMap()
        for (id in moved) at[id] = at.getValue(id) + by
        clearRoom(pieces, listOf(moved), at, scene.atoms.associate { it.id to radius(it.elementId) })
        return execute(history, scene, emptyList(), at)
    }

    private fun execute(history: SceneHistory, scene: SceneState, commands: List<SceneCommand>, at: Map<String, ScenePoint>): SceneHistory {
        val moves = scene.atoms.mapNotNull { a ->
            at.getValue(a.id).takeIf { hypot(it.x - a.x, it.y - a.y) > 0.01f }?.let { SceneCommand.MoveAtom(a.id, a.x, a.y, it.x, it.y) }
        }
        val all = commands + moves
        return if (all.isEmpty()) history else history.execute(all.singleOrNull() ?: SceneCommand.Batch(all))
    }

    /** Slides overlapping pieces apart. [anchors] stay put unless they overlap each other. */
    private fun clearRoom(pieces: List<List<String>>, anchors: List<List<String>>, at: MutableMap<String, ScenePoint>, r: Map<String, Float>) {
        repeat(200) {
            var moved = false
            for (i in pieces.indices) for (j in i + 1 until pieces.size) {
                var worst = 0f
                var dir = ScenePoint(0f, 0f)
                var sum = ScenePoint(0f, 0f)
                for (a in pieces[i]) for (b in pieces[j]) {
                    val d = at.getValue(b) - at.getValue(a)
                    val dist = hypot(d.x, d.y)
                    val overlap = r.getValue(a) + r.getValue(b) + PIECE_GAP - dist
                    if (overlap <= 0f) continue
                    val away = if (dist > 0.01f) ScenePoint(d.x / dist, d.y / dist) else ScenePoint(cos(i + j.toFloat()), sin(i + j.toFloat()))
                    sum += ScenePoint(away.x * overlap, away.y * overlap)
                    if (overlap > worst) {
                        worst = overlap
                        dir = away
                    }
                }
                if (worst <= 0.5f) continue
                moved = true
                // Caught between two atoms that push opposite ways: slip out sideways instead of bouncing.
                val total = hypot(sum.x, sum.y)
                dir = if (total > worst * 0.5f) ScenePoint(sum.x / total, sum.y / total) else ScenePoint(-dir.y, dir.x)
                val fixedI = pieces[i] in anchors
                val fixedJ = pieces[j] in anchors
                val shareI = if (fixedI == fixedJ) 0.5f else if (fixedI) 0f else 1f
                for (id in pieces[i]) at[id] = at.getValue(id) - ScenePoint(dir.x * worst * shareI, dir.y * worst * shareI)
                for (id in pieces[j]) at[id] = at.getValue(id) + ScenePoint(dir.x * worst * (1 - shareI), dir.y * worst * (1 - shareI))
            }
            if (!moved) return
        }
    }
}
