package com.sparklab.feature.game.scene

import androidx.compose.ui.geometry.Offset
import com.sparklab.engine.model.SceneBond
import com.sparklab.engine.model.SceneState

/** How far from the middle of the visible bond a tap still means the bond. */
private const val BOND_TARGET = 16f

/**
 * The bond a tap at [p] means, or null. Bonded atoms sit close together, so
 * their generous touch circles cover the bond between them: the middle of
 * the visible bond gets its own target, which wins over the atoms.
 * Only for taps and long presses; a drag from here still takes the atom.
 */
internal fun SceneState.bondAt(p: Offset, position: (atomId: String) -> Offset?, radius: (elementId: String) -> Float): SceneBond? =
    bonds.mapNotNull { bond ->
        val a = position(bond.atomAId) ?: return@mapNotNull null
        val b = position(bond.atomBId) ?: return@mapNotNull null
        val length = (b - a).getDistance()
        if (length == 0f) return@mapNotNull null
        val rimA = radius(atom(bond.atomAId)?.elementId ?: return@mapNotNull null)
        val rimB = radius(atom(bond.atomBId)?.elementId ?: return@mapNotNull null)
        // Middle of the part between the two rims, not between the centres.
        val middle = a + (b - a) * ((rimA + (length - rimB)) / 2 / length)
        bond to (p - middle).getDistance()
    }.filter { it.second <= BOND_TARGET }.minByOrNull { it.second }?.first

internal fun distanceToSegment(p: Offset, a: Offset, b: Offset): Float {
    val ab = b - a
    val lengthSq = ab.x * ab.x + ab.y * ab.y
    if (lengthSq == 0f) return (p - a).getDistance()
    val t = (((p - a).x * ab.x + (p - a).y * ab.y) / lengthSq).coerceIn(0f, 1f)
    return (p - (a + ab * t)).getDistance()
}
