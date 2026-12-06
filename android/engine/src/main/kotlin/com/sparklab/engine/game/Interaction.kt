package com.sparklab.engine.game

import com.sparklab.engine.model.SceneAtom
import kotlin.math.sqrt

/** Port of src/engine/interaction.ts. */

enum class NudgeDirection { UP, DOWN, LEFT, RIGHT }

fun nudgePosition(x: Float, y: Float, direction: NudgeDirection, step: Float = 10f): Pair<Float, Float> =
    when (direction) {
        NudgeDirection.UP -> x to y - step
        NudgeDirection.DOWN -> x to y + step
        NudgeDirection.LEFT -> x - step to y
        NudgeDirection.RIGHT -> x + step to y
    }

fun findNearestAtom(selected: SceneAtom, all: List<SceneAtom>, maxDistance: Float = 150f): SceneAtom? {
    var nearest: SceneAtom? = null
    var nearestDist = Float.POSITIVE_INFINITY
    for (atom in all) {
        if (atom.id == selected.id) continue
        val dx = atom.x - selected.x
        val dy = atom.y - selected.y
        val dist = sqrt(dx * dx + dy * dy)
        if (dist < nearestDist && dist < maxDistance) {
            nearestDist = dist
            nearest = atom
        }
    }
    return nearest
}

fun shouldTapBond(selectedId: String?, tappedId: String): Boolean = selectedId != null && selectedId != tappedId

/** A pointer sequence is a tap (not a drag) if it barely moved and was short. */
fun isTapGesture(
    startX: Float,
    startY: Float,
    endX: Float,
    endY: Float,
    durationMs: Long,
    moveThreshold: Float = 5f,
    durationThresholdMs: Long = 400,
): Boolean {
    val dx = endX - startX
    val dy = endY - startY
    return sqrt(dx * dx + dy * dy) <= moveThreshold && durationMs < durationThresholdMs
}
