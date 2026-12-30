package com.sparklab.feature.game.scene

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import com.sparklab.core.ui.theme.LocalReducedMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Where each atom is drawn right now, on its way to where the scene says it belongs. */
@Stable
class GlidingPositions {
    internal val atoms = mutableStateMapOf<String, Animatable<Offset, AnimationVector2D>>()
    internal var started = false

    operator fun get(id: String): Offset? = atoms[id]?.value

    /** Puts atoms somewhere at once (the end of a drag), so they don't glide back from their old place. */
    internal suspend fun jump(to: Map<String, Offset>) = to.forEach { (id, at) -> atoms[id]?.snapTo(at) }
}

/**
 * Animates atoms towards [targets] with a soft spring: joined atoms swing
 * into the molecule's shape instead of jumping. The first picture (and
 * everything with reduced motion) appears in place. [entry] gives new
 * atoms a starting point; by default they appear where they belong.
 */
@Composable
internal fun rememberGlidingPositions(
    targets: Map<String, Offset>,
    entry: (new: Map<String, Offset>) -> Map<String, Offset> = { it },
): GlidingPositions {
    val reducedMotion = LocalReducedMotion.current
    val positions = remember { GlidingPositions() }
    LaunchedEffect(targets) {
        val atoms = positions.atoms
        (atoms.keys - targets.keys).toList().forEach(atoms::remove)
        val snap = reducedMotion || !positions.started
        val new = targets.filterKeys { it !in atoms }
        if (new.isNotEmpty()) (if (snap) new else entry(new)).forEach { (id, at) -> atoms[id] = Animatable(at, Offset.VectorConverter) }
        positions.started = true
        coroutineScope {
            targets.forEach { (id, at) ->
                val atom = atoms[id] ?: return@forEach
                if (atom.value == at && !atom.isRunning) return@forEach
                launch { if (snap) atom.snapTo(at) else atom.animateTo(at, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow * 1.3f)) }
            }
        }
    }
    return positions
}
