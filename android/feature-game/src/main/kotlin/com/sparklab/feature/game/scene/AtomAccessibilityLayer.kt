package com.sparklab.feature.game.scene

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.sparklab.core.ui.R
import com.sparklab.engine.model.Element
import com.sparklab.engine.model.SceneState
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * One invisible accessibility node per atom, placed over the atom on the
 * canvas: the TalkBack counterpart of the web's keyboard overlay
 * (components/CanvasAccessibilityOverlay.tsx).
 *
 * - Exploring by touch finds atoms where they are drawn; swiping visits
 *   them in scene order. Each reads like the web's label, e.g. "Oxygen
 *   atom. Position 12, -40. 2 bonds.", plus "selected".
 * - Double-tap does exactly what a tap does ([onTap]: select, then bond,
 *   with the same rules, sounds and feedback).
 * - TalkBack's actions menu offers what the web maps to keys: bond to the
 *   nearest atom (Enter), move by 10 units (arrows) and delete (Delete).
 *
 * The nodes carry semantics only, no pointer input, so they never get in
 * the way of normal touches on the canvas.
 */
@Composable
fun AtomAccessibilityLayer(
    scene: SceneState,
    elementFor: (String) -> Element?,
    view: SceneViewState,
    selectedAtomId: String?,
    onTap: (atomId: String) -> Unit,
    onBondNearest: (atomId: String) -> Unit,
    onNudge: (atomId: String, dx: Float, dy: Float) -> Unit,
    onDelete: (atomId: String) -> Unit,
    nudgeStep: Float,
) {
    if (view.size.width == 0) return
    val density = LocalDensity.current.density
    val bondNearest = stringResource(R.string.android_a11y_bond_nearest)
    val up = stringResource(R.string.android_a11y_move_up)
    val down = stringResource(R.string.android_a11y_move_down)
    val left = stringResource(R.string.android_a11y_move_left)
    val right = stringResource(R.string.android_a11y_move_right)
    val delete = stringResource(R.string.common_delete)

    for (atom in scene.atoms) {
        val element = elementFor(atom.elementId)
        val bonds = scene.bonds.count { it.atomAId == atom.id || it.atomBId == atom.id }
        val label = pluralStringResource(
            R.plurals.canvas_a11y_atom_aria, bonds,
            element?.name ?: atom.elementId, atom.x.roundToInt().toString(), atom.y.roundToInt().toString(), bonds.toString(),
        )
        // Same footprint as the touch target: the atom, but never smaller than the 40-unit hit radius.
        val radiusDp = max(SceneRenderer.atomRadius(element), SceneRenderer.HIT_RADIUS) * view.zoom
        val center = view.sceneToScreen(androidx.compose.ui.geometry.Offset(atom.x, atom.y), density)
        val half = radiusDp * density
        Box(
            Modifier
                .offset { IntOffset((center.x - half).roundToInt(), (center.y - half).roundToInt()) }
                .size((radiusDp * 2).dp)
                .semantics {
                    contentDescription = label
                    selected = atom.id == selectedAtomId
                    onClick { onTap(atom.id); true }
                    customActions = listOf(
                        CustomAccessibilityAction(bondNearest) { onBondNearest(atom.id); true },
                        CustomAccessibilityAction(up) { onNudge(atom.id, 0f, -nudgeStep); true },
                        CustomAccessibilityAction(down) { onNudge(atom.id, 0f, nudgeStep); true },
                        CustomAccessibilityAction(left) { onNudge(atom.id, -nudgeStep, 0f); true },
                        CustomAccessibilityAction(right) { onNudge(atom.id, nudgeStep, 0f); true },
                        CustomAccessibilityAction(delete) { onDelete(atom.id); true },
                    )
                },
        )
    }
}
