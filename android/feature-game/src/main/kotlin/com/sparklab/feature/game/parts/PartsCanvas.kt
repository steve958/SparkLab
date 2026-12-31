package com.sparklab.feature.game.parts

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.sparklab.core.ui.R
import com.sparklab.core.ui.theme.LocalReducedMotion
import com.sparklab.core.ui.theme.tokenColor
import com.sparklab.engine.game.PartsBuilder
import com.sparklab.engine.game.PartsLayout
import com.sparklab.engine.model.Element
import com.sparklab.engine.model.SceneState
import com.sparklab.feature.game.scene.SceneRenderer.drawBond
import com.sparklab.feature.game.scene.bondAt
import com.sparklab.feature.game.scene.rememberGlidingPositions

private val Amber = Color(0xFFF59E0B)

/**
 * The bench of an advanced mission. Pieces arrange themselves and always
 * fit the screen ([PartsLayout.arrange]), so there is nothing to drag or
 * zoom: slide from one atom to another to join them, or tap both. Tapping a
 * bond selects it.
 */
@Composable
internal fun PartsCanvas(
    scene: SceneState,
    elementFor: (String) -> Element?,
    selectedAtomId: String?,
    selectedBondId: String?,
    onJoin: (from: String, to: String) -> Unit,
    onAtomTap: (String) -> Unit,
    onBondTap: (String) -> Unit,
    onBackgroundTap: () -> Unit,
    modifier: Modifier = Modifier,
) = BoxWithConstraints(modifier) {
    val density = LocalDensity.current.density
    // Room at the rim, so a selected atom's ring isn't cut off.
    val margin = 14f
    val arranged = remember(scene, maxWidth, maxHeight) {
        PartsLayout.arrange(scene, maxWidth.value - 2 * margin, maxHeight.value - 2 * margin, maxScale = 1.35f)
    }
    val zoom by animateFloatAsState(arranged.scale, label = "partsZoom")
    val shownZoom = if (LocalReducedMotion.current) arranged.scale else zoom
    val targets = remember(arranged) {
        arranged.at.mapValues { (_, p) -> Offset(p.x * arranged.scale + margin, p.y * arranged.scale + margin) }
    }
    val height = maxHeight.value
    val positions = rememberGlidingPositions(targets) { new -> new.mapValues { Offset(it.value.x, height + 40f) } }

    var from by remember { mutableStateOf<String?>(null) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    val sceneNow by rememberUpdatedState(scene)
    val scaleNow by rememberUpdatedState(arranged.scale)
    val joinNow by rememberUpdatedState(onJoin)
    val atomNow by rememberUpdatedState(onAtomTap)
    val bondNow by rememberUpdatedState(onBondTap)
    val backgroundNow by rememberUpdatedState(onBackgroundTap)
    val measurer = rememberTextMeasurer()

    Canvas(
        Modifier.fillMaxSize().systemGestureExclusion().pointerInput(density) {
            fun atomAt(p: Offset): String? = sceneNow.atoms
                .mapNotNull { a -> positions[a.id]?.let { a.id to (it - p).getDistance() } }
                .filter { it.second <= maxOf(PartsLayout.ATOM_RADIUS * scaleNow + 8f, 22f) }.minByOrNull { it.second }?.first

            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                val start = down.position / density
                val first = atomAt(start)
                var moved = false
                try {
                    var now = start
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                        now = change.position / density
                        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                        if (moved && first != null) {
                            finger = now
                            from = first
                        }
                        change.consume()
                        if (!change.pressed) break
                    }
                    if (moved) {
                        val to = atomAt(now)
                        if (first != null && to != null && to != first) joinNow(first, to)
                    } else {
                        val bond = sceneNow.bondAt(start / scaleNow, { positions[it]?.div(scaleNow) }, { PartsLayout.ATOM_RADIUS })
                        if (bond != null) bondNow(bond.id) else if (first != null) atomNow(first) else backgroundNow()
                    }
                } finally {
                    from = null
                }
            }
        },
    ) {
        withTransform({ scale(density * shownZoom, density * shownZoom, Offset.Zero) }) {
            val atoms = scene.atoms.mapNotNull { a -> positions[a.id]?.let { a.copy(x = it.x / shownZoom, y = it.y / shownZoom) } }
            val byId = atoms.associateBy { it.id }
            from?.let(byId::get)?.let { drawLine(Amber, Offset(it.x, it.y), finger / shownZoom, strokeWidth = 14f, cap = StrokeCap.Round, alpha = 0.75f) }
            for (b in scene.bonds) {
                val a = byId[b.atomAId] ?: continue
                val c = byId[b.atomBId] ?: continue
                drawBond(b, a, c, elementFor(a.elementId)?.tokenColor(), elementFor(c.elementId)?.tokenColor(), selected = b.id == selectedBondId)
            }
            for (a in atoms) {
                val picked = a.id == selectedAtomId || a.id == from
                drawPartAtom(Offset(a.x, a.y), PartsBuilder.label(scene, a.id), elementFor(a.elementId)?.tokenColor() ?: Color.Gray, picked, measurer)
            }
        }
    }

    // TalkBack: one node per atom; double-tap one, then another, to join them or strengthen their bond.
    for (atom in scene.atoms) {
        val center = targets[atom.id] ?: continue
        val label = stringResource(R.string.android_parts_atom_aria, PartsBuilder.label(scene, atom.id), scene.bondsOf(atom.id).size)
        Box(
            Modifier.offset((center.x - 22f).dp, (center.y - 22f).dp).size(44.dp).semantics {
                contentDescription = label
                selected = atom.id == selectedAtomId
                onClick { onAtomTap(atom.id); true }
            },
        )
    }
}

/** An atom with its hydrogens written in: "CH₃". */
internal fun DrawScope.drawPartAtom(center: Offset, label: String, color: Color, selected: Boolean, measurer: TextMeasurer) {
    val r = PartsLayout.ATOM_RADIUS
    if (selected) drawCircle(Amber, r + 5f, center, style = Stroke(4f))
    drawCircle(
        Brush.radialGradient(
            0f to lerp(color, Color.White, 0.35f), 0.55f to color, 1f to lerp(color, Color.Black, 0.22f),
            center = center + Offset(-0.24f * r, -0.36f * r), radius = r * 1.3f,
        ),
        r, center,
    )
    drawCircle(lerp(color, Color.Black, 0.35f), r, center, style = Stroke(1.5f))
    val size = if (label.length == 1) 1f else if (label.length == 2) 0.8f else 0.68f
    val text = measurer.measure(label, TextStyle(color = if (color.luminance() > 0.4f) Color(0xFF1E293B) else Color.White, fontSize = (r * size).toSp(), fontWeight = FontWeight.Bold))
    drawText(text, topLeft = center - Offset(text.size.width / 2f, text.size.height / 2f))
}
