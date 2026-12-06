package com.sparklab.feature.game.scene

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import com.sparklab.core.ui.theme.LocalReducedMotion
import com.sparklab.core.ui.theme.tokenColor
import com.sparklab.engine.chem.Bohr
import com.sparklab.engine.chem.Electrons
import com.sparklab.engine.model.BondRule
import com.sparklab.engine.model.Element
import com.sparklab.engine.model.ReactionSide
import com.sparklab.engine.model.SceneAtom
import com.sparklab.engine.model.SceneState
import com.sparklab.feature.game.Shake
import com.sparklab.feature.game.scene.SceneRenderer.drawAtom
import com.sparklab.feature.game.scene.SceneRenderer.drawBond
import com.sparklab.feature.game.scene.SceneRenderer.drawBondFlow
import com.sparklab.feature.game.scene.SceneRenderer.drawNucleus
import com.sparklab.feature.game.scene.SceneRenderer.drawShells
import com.sparklab.feature.game.scene.SceneRenderer.drawChargePill
import com.sparklab.feature.game.scene.SceneRenderer.drawValenceDots
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

/**
 * Pan/zoom of the scene, hoisted so the game screen can convert between
 * screen and scene coordinates (e.g. to spawn atoms at the visible centre).
 * screen = scene × (density × zoom) + pan. A null pan means "scene origin at
 * the canvas centre".
 */
@Stable
class SceneViewState {
    var pan by mutableStateOf<Offset?>(null)
    var zoom by mutableFloatStateOf(1f)
    var size by mutableStateOf(IntSize.Zero)

    fun effectivePan(): Offset = pan ?: Offset(size.width / 2f, size.height / 2f)
    fun scale(density: Float) = density * zoom
    fun screenToScene(p: Offset, density: Float): Offset = (p - effectivePan()) / scale(density)
    fun sceneToScreen(p: Offset, density: Float): Offset = p * scale(density) + effectivePan()

    /** Reaction side from the screen half, like the web's zone overlay (fixed to the canvas, not the scene). */
    fun sideAt(screenX: Float): ReactionSide = if (screenX < size.width / 2f) ReactionSide.REACTANTS else ReactionSide.PRODUCTS

    companion object {
        const val MIN_ZOOM = 0.4f
        const val MAX_ZOOM = 4f
    }
}

@Composable
fun rememberSceneViewState() = remember { SceneViewState() }

/** What the canvas needs from the game state for drawing. */
data class SceneDecorations(
    val selectedAtomId: String? = null,
    val selectedBondId: String? = null,
    /** atomId → true (would bond, green ring) / false (refused, red ring). */
    val connectionHints: Map<String, Boolean> = emptyMap(),
    /** Atoms the current hint points at (pulsing amber rings). */
    val hintAtomIds: List<String> = emptyList(),
    val shake: Shake? = null,
    val reactionZones: Boolean = false,
)

/**
 * The molecule-builder canvas: Compose replacement for the Pixi stage in
 * src/game/PixiApp.tsx. Scene units are dp-sized.
 *
 * Gestures (same model as the web):
 *  - tap atom → [onAtomTap] (select / bond / upgrade is decided by the ViewModel)
 *  - drag atom → one [onAtomMoved] on release, with the screen-half side
 *  - tap bond → [onBondTap]; long-press atom or bond (600 ms) → [onAtomLongPress] / [onBondLongPress]
 *  - one-finger pan and pinch zoom on empty space; tap empty space → [onBackgroundTap]
 *  - mouse wheel zooms around the pointer (Chromebooks, mice), 0.1× per notch like the web
 *
 * Bohr zoom (as on the web): from 1.6× the view cross-fades into "look
 * inside the atom", fully shown at 1.8×: protons and neutrons in each
 * nucleus, electrons orbiting on shells, and amber electrons shared along
 * covalent bonds or moving across ionic ones. Reduced motion freezes them.
 *
 * Layers, bottom to top (web zIndex order): bonds, bond flow, connection
 * and hint rings, atom bodies, nuclei, shells, stability rings + Lewis
 * dots + charge pills.
 *
 * TalkBack: [AtomAccessibilityLayer] puts a node over each atom.
 *
 * Not ported yet: mouse-hover bond preview, hardware-keyboard nudge.
 */
@Composable
fun SceneCanvas(
    scene: SceneState,
    elementFor: (String) -> Element?,
    bondRules: List<BondRule>,
    view: SceneViewState,
    decorations: SceneDecorations,
    onAtomTap: (atomId: String) -> Unit,
    onAtomMoved: (atomId: String, x: Float, y: Float, side: ReactionSide) -> Unit,
    onBondTap: (bondId: String) -> Unit,
    onAtomLongPress: (atomId: String, screen: Offset) -> Unit,
    onBondLongPress: (bondId: String, screen: Offset) -> Unit,
    onBackgroundTap: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = "",
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current.density
    var dragging by remember { mutableStateOf<Pair<String, Offset>?>(null) }

    val currentScene by rememberUpdatedState(scene)
    val currentElementFor by rememberUpdatedState(elementFor)
    val onAtomTapState by rememberUpdatedState(onAtomTap)
    val onAtomMovedState by rememberUpdatedState(onAtomMoved)
    val onBondTapState by rememberUpdatedState(onBondTap)
    val onAtomLongPressState by rememberUpdatedState(onAtomLongPress)
    val onBondLongPressState by rememberUpdatedState(onBondLongPress)
    val onBackgroundTapState by rememberUpdatedState(onBackgroundTap)

    // Per-scene electron bookkeeping (charges, Lewis dots, stability), recomputed only when the scene changes.
    val valence = remember(scene, bondRules) {
        scene.atoms.associate { atom ->
            atom.id to elementFor(atom.elementId)?.let { Electrons.valenceState(atom, it, scene, bondRules) }
        }
    }

    // Bohr shells per atom: neutral shells minus ionic charge and covalently shared electrons.
    val shells = remember(scene, bondRules) {
        scene.atoms.associate { atom ->
            val base = elementFor(atom.elementId)?.shellOccupancy.orEmpty()
            atom.id to Electrons.effectiveShellOccupancy(base, Electrons.formalCharge(atom, scene, bondRules), Electrons.covalentBondOrder(atom.id, scene))
        }
    }

    // Animation clock for orbiting/flowing electrons: runs only while the Bohr layers are visible and motion is allowed.
    val bohrAlpha = Bohr.fade(view.zoom)
    var timeSec by remember { mutableFloatStateOf(0f) }
    val animateBohr = bohrAlpha > 0f && !LocalReducedMotion.current
    LaunchedEffect(animateBohr) {
        if (!animateBohr) return@LaunchedEffect
        val offset = timeSec
        val start = withFrameNanos { it }
        while (true) withFrameNanos { timeSec = offset + (it - start) / 1_000_000_000f }
    }

    // Shake: 300 ms decaying wiggle, 8 scene units, like the web's shakeSprite(…, 8, 300).
    val shakeProgress = remember { Animatable(1f) }
    val reducedMotion = LocalReducedMotion.current
    LaunchedEffect(decorations.shake) {
        // Reduced motion: no wiggle (the error toast still explains the refusal), as on the web.
        if (decorations.shake != null && !reducedMotion) {
            shakeProgress.snapTo(0f)
            shakeProgress.animateTo(1f, tween(300, easing = LinearEasing))
        }
    }
    val pulsing by rememberInfiniteTransition(label = "hintPulse").animateFloat(
        initialValue = 0.35f, targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "hintPulseAlpha",
    )
    val pulse = if (reducedMotion) 0.9f else pulsing

    Canvas(
        modifier = modifier
            // Panned or zoomed atoms must not paint over the element tray or bottom bar.
            .clipToBounds()
            .onSizeChanged { view.size = it }
            .semantics {
                if (contentDescription.isNotEmpty()) this.contentDescription = contentDescription
                // Announce "Scene has N atoms and M bonds." when it changes, like the web's live region.
                liveRegion = LiveRegionMode.Polite
            }
            .pointerInput(Unit) {
                // Wheel zoom anchored to the pointer, like the web's wheel handler (deltaY × 0.001 ≈ 0.1 per notch).
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type != PointerEventType.Scroll) continue
                        val change = event.changes.firstOrNull() ?: continue
                        val dy = change.scrollDelta.y
                        if (dy == 0f) continue
                        val oldZoom = view.zoom
                        val newZoom = (oldZoom - dy * WHEEL_ZOOM_PER_NOTCH).coerceIn(SceneViewState.MIN_ZOOM, SceneViewState.MAX_ZOOM)
                        if (newZoom != oldZoom) {
                            val p = view.effectivePan()
                            view.pan = change.position - (change.position - p) * (newZoom / oldZoom)
                            view.zoom = newZoom
                        }
                        change.consume()
                    }
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val scale = view.scale(density)
                    val scenePos = view.screenToScene(down.position, density)

                    val hitAtom = currentScene.atoms.lastOrNull { atom ->
                        val r = max(SceneRenderer.atomRadius(currentElementFor(atom.elementId)), SceneRenderer.HIT_RADIUS)
                        (Offset(atom.x, atom.y) - scenePos).getDistance() <= r
                    }
                    val hitBond = if (hitAtom == null) {
                        val tolerance = 14f
                        currentScene.bonds.firstOrNull { b ->
                            val a = currentScene.atom(b.atomAId)
                            val c = currentScene.atom(b.atomBId)
                            a != null && c != null && distanceToSegment(scenePos, Offset(a.x, a.y), Offset(c.x, c.y)) <= tolerance
                        }
                    } else null
                    val slop = viewConfiguration.touchSlop

                    // Tap, long-press or movement? Same thresholds as the web (600 ms long press).
                    var lastChange: PointerInputChange? = null
                    val outcome = if (hitAtom != null || hitBond != null) {
                        withTimeoutOrNull(LONG_PRESS_MS) {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull Press.UP
                                lastChange = change
                                if (!change.pressed) return@withTimeoutOrNull Press.UP
                                if ((change.position - down.position).getDistance() > slop) return@withTimeoutOrNull Press.MOVED
                            }
                            @Suppress("UNREACHABLE_CODE") Press.UP
                        } ?: Press.LONG
                    } else Press.MOVED

                    when {
                        outcome == Press.LONG -> {
                            if (hitAtom != null) onAtomLongPressState(hitAtom.id, down.position)
                            else if (hitBond != null) onBondLongPressState(hitBond.id, down.position)
                            // Swallow the rest of the press.
                            do {
                                val event = awaitPointerEvent()
                                event.changes.forEach { it.consume() }
                            } while (event.changes.any { it.pressed })
                        }

                        outcome == Press.UP && hitAtom != null -> onAtomTapState(hitAtom.id)
                        outcome == Press.UP && hitBond != null -> onBondTapState(hitBond.id)

                        hitAtom != null -> {
                            // Drag the atom; the scene only changes on release (one undo step).
                            var pos = Offset(hitAtom.x, hitAtom.y) + ((lastChange?.position ?: down.position) - down.position) / scale
                            dragging = hitAtom.id to pos
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                // Apply movement before checking release: the up event can carry the final delta.
                                pos += (change.position - change.previousPosition) / scale
                                change.consume()
                                if (!change.pressed) break
                                dragging = hitAtom.id to pos
                            }
                            dragging = null
                            val screen = view.sceneToScreen(pos, density)
                            onAtomMovedState(hitAtom.id, pos.x, pos.y, view.sideAt(screen.x))
                        }

                        else -> {
                            // Background (or a bond dragged): pan + pinch zoom around the centroid.
                            var moved = hitBond != null
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.changes.none { it.pressed }) break
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = true)
                                if ((zoomChange != 1f || panChange != Offset.Zero) && centroid != Offset.Unspecified) {
                                    val oldZoom = view.zoom
                                    val newZoom = (oldZoom * zoomChange).coerceIn(SceneViewState.MIN_ZOOM, SceneViewState.MAX_ZOOM)
                                    val p = view.effectivePan()
                                    view.pan = centroid - (centroid - p) * (newZoom / oldZoom) + panChange
                                    view.zoom = newZoom
                                    if (panChange.getDistance() > slop / 4 || zoomChange != 1f) moved = true
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                            if (!moved) onBackgroundTapState()
                        }
                    }
                }
            },
    ) {
        if (decorations.reactionZones) {
            // Screen-fixed halves, like the web's zone overlay.
            drawRect(Color(0x140EA5E9), size = size.copy(width = size.width / 2f))
            drawRect(Color(0x1416A34A), topLeft = Offset(size.width / 2f, 0f), size = size.copy(width = size.width / 2f))
            drawLine(
                Color(0x6664748B), Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height),
                strokeWidth = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f)),
            )
        }

        val pan = view.effectivePan()
        val scale = view.scale(density)
        val drag = dragging
        val shakeId = decorations.shake?.atomId
        val shakeDx = if (shakeId != null && shakeProgress.value < 1f) {
            val t = shakeProgress.value
            (sin(t * 2 * PI * 3) * 8 * (1 - t)).toFloat()
        } else 0f
        val atoms: List<SceneAtom> = currentScene.atoms.map { a ->
            when {
                drag != null && drag.first == a.id -> a.copy(x = drag.second.x, y = drag.second.y)
                a.id == shakeId && shakeDx != 0f -> a.copy(x = a.x + shakeDx)
                else -> a
            }
        }
        val byId = atoms.associateBy { it.id }

        withTransform({
            translate(pan.x, pan.y)
            scale(scale, scale, pivot = Offset.Zero)
        }) {
            // 1. Bonds.
            for (bond in currentScene.bonds) {
                val a = byId[bond.atomAId] ?: continue
                val b = byId[bond.atomBId] ?: continue
                drawBond(bond, a, b, elementFor(a.elementId)?.tokenColor(), elementFor(b.elementId)?.tokenColor(), bond.id == decorations.selectedBondId)
            }
            // 2. Bond flow (Bohr zoom).
            if (bohrAlpha > 0f) {
                for (bond in currentScene.bonds) {
                    val a = byId[bond.atomAId] ?: continue
                    val b = byId[bond.atomBId] ?: continue
                    val flow = Bohr.bondFlow(
                        a.x, a.y, SceneRenderer.atomRadius(elementFor(a.elementId)),
                        b.x, b.y, SceneRenderer.atomRadius(elementFor(b.elementId)),
                        bond.bondType, Bohr.ionicDonorIsA(bondRules, a.elementId, b.elementId), timeSec, reducedMotion,
                    )
                    drawBondFlow(flow, bohrAlpha)
                }
            }
            // 3. Connection-hint and hint rings, under the atom bodies.
            for (atom in atoms) {
                val r = SceneRenderer.atomRadius(elementFor(atom.elementId))
                val center = Offset(atom.x, atom.y)
                decorations.connectionHints[atom.id]?.let { bondable ->
                    if (bondable) drawCircle(Color(0x8C16A34A), r + 7f, center, style = Stroke(2f))
                    else drawCircle(Color(0x47DC2626), r + 7f, center, style = Stroke(1.5f))
                }
                if (atom.id in decorations.hintAtomIds) {
                    drawCircle(Color(0xFFF59E0B).copy(alpha = pulse), r + 12f, center, style = Stroke(3f))
                }
            }
            // 4. Atom bodies.
            for (atom in atoms) {
                drawAtom(atom, elementFor(atom.elementId), selected = atom.id == decorations.selectedAtomId, textMeasurer = textMeasurer)
            }
            // 5–6. Nuclei, then shells (Bohr zoom).
            if (bohrAlpha > 0f) {
                for (atom in atoms) {
                    val element = elementFor(atom.elementId) ?: continue
                    drawNucleus(Offset(atom.x, atom.y), SceneRenderer.atomRadius(element), element.atomicNumber, Bohr.neutrons(element), bohrAlpha)
                }
                for (atom in atoms) {
                    val element = elementFor(atom.elementId) ?: continue
                    drawShells(Offset(atom.x, atom.y), SceneRenderer.atomRadius(element), shells[atom.id].orEmpty(), timeSec, reducedMotion, bohrAlpha)
                }
            }
            // 7. Stability rings, Lewis dots and charge pills.
            for (atom in atoms) {
                val v = valence[atom.id] ?: continue
                val r = SceneRenderer.atomRadius(elementFor(atom.elementId))
                val center = Offset(atom.x, atom.y)
                if (v.isStable) drawCircle(Color(0x8C16A34A), r + 3f, center, style = Stroke(1.5f))
                drawValenceDots(center, r, v.loneElectrons)
                if (v.formalCharge != 0) drawChargePill(center, r, v.formalCharge, textMeasurer)
            }
        }
    }
}

private enum class Press { UP, MOVED, LONG }

private const val LONG_PRESS_MS = 600L

private const val WHEEL_ZOOM_PER_NOTCH = 0.1f

private fun distanceToSegment(p: Offset, a: Offset, b: Offset): Float {
    val ab = b - a
    val lengthSq = ab.x * ab.x + ab.y * ab.y
    if (lengthSq == 0f) return (p - a).getDistance()
    val t = (((p - a).x * ab.x + (p - a).y * ab.y) / lengthSq).coerceIn(0f, 1f)
    return (p - (a + ab * t)).getDistance()
}
