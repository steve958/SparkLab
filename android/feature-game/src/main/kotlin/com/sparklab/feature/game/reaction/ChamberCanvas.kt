package com.sparklab.feature.game.reaction

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sparklab.core.ui.R
import com.sparklab.core.ui.theme.LocalReducedMotion
import com.sparklab.core.ui.theme.tokenColor
import com.sparklab.engine.game.ChamberLayout
import com.sparklab.engine.game.ReactionChamber
import com.sparklab.engine.model.Element
import com.sparklab.engine.model.SceneBond
import com.sparklab.engine.model.SceneState
import com.sparklab.feature.game.scene.SceneRenderer
import com.sparklab.feature.game.scene.SceneRenderer.drawAtom
import com.sparklab.feature.game.scene.SceneRenderer.drawBond
import com.sparklab.feature.game.scene.bondAt
import com.sparklab.feature.game.scene.rememberGlidingPositions
import java.util.UUID
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

private val Amber = Color(0xFFF59E0B)
private val MadeGreen = Color(0xFF16A34A)

/**
 * The atoms in the reaction chamber. Positions come from [ChamberLayout];
 * this animates towards them, keyed by [ReactionChamber.identity] so an
 * atom glides on when the spark swaps it for its loose copy.
 *
 * Touch, once sparked: slide a finger from atom to atom to join them (one
 * undo step per swipe), or tap one atom and then another; tap a bond to
 * break it. Swipes are forgiving: an atom that is only passed over is
 * skipped when bonding it can't lead to a product. Lifting the finger on
 * it is a choice, so then it joins, and the player learns why it's wrong.
 */
@Composable
internal fun ChamberCanvas(
    live: SceneState,
    /** The places waiting for molecules; null once sparked. */
    recipe: ReactionChamber.Recipe?,
    showOutlines: Boolean,
    /** Height of the header drawn over the top of the chamber. */
    headerHeight: Dp,
    sparked: Boolean,
    complete: Boolean,
    made: List<ReactionChamber.Made>,
    elementFor: (String) -> Element?,
    selectedAtomId: String?,
    hintAtomIds: List<String>,
    /** 0–1 while the spark button is held: the molecules start to shake. */
    heat: State<Float>,
    /** Where new molecules fly in from: fraction of the chamber's width. */
    entryX: Float,
    canJoin: Boolean,
    planSwipe: (pending: List<SceneBond>, fromId: String, toId: String) -> ReactionChamber.Join,
    onSwipe: (bonds: List<SceneBond>, refusal: String?) -> Unit,
    onAtomTap: (String) -> Unit,
    onBondTap: (String) -> Unit,
    onOutlineTap: (moleculeId: String) -> Unit,
    modifier: Modifier = Modifier,
) = BoxWithConstraints(modifier) {
    val density = LocalDensity.current.density
    // Chamber units are dp at normal size; small windows shrink everything, tablets enlarge it.
    val zoom = minOf(maxWidth.value / 340f, (maxHeight - headerHeight).value / 376f).coerceIn(0.55f, 1.5f)
    val scale = density * zoom
    val width = maxWidth.value / zoom
    val height = maxHeight.value / zoom
    fun radius(symbol: String) = SceneRenderer.atomRadius(elementFor(symbol))

    val top = headerHeight.value / zoom
    val places = remember(live, recipe, sparked, complete, width, height, top) {
        // Finished: lined up in rows again, like the molecules that went in.
        ChamberLayout.place(recipe?.scene ?: live, scattered = sparked && !complete, width, height, top, ::radius).mapValues { Offset(it.value.x, it.value.y) }
    }
    val targets = remember(places, live) { live.atoms.mapNotNull { a -> places[a.id]?.let { a.id to it } }.toMap() }

    val reducedMotion = LocalReducedMotion.current
    val byIdentity = remember(targets) { targets.mapKeys { ReactionChamber.identity(it.key) } }
    val positions = rememberGlidingPositions(byIdentity) { new ->
        // New molecules fly in, whole, from their card.
        val middle = new.values.fold(Offset.Zero, Offset::plus) / new.size.toFloat()
        val from = Offset(width * entryX, height + 60f)
        new.mapValues { from + (it.value - middle) }
    }
    fun at(atomId: String): Offset? = positions[ReactionChamber.identity(atomId)]

    // One soft ring when the bonds break, and one around each newly finished molecule.
    val burst = remember { Animatable(1f) }
    var wasSparked by remember { mutableStateOf(sparked) }
    LaunchedEffect(sparked) {
        val fresh = sparked && !wasSparked
        wasSparked = sparked
        if (fresh && !reducedMotion) {
            burst.snapTo(0f)
            burst.animateTo(1f, tween(900, easing = LinearOutSlowInEasing))
        }
    }
    val glow = remember { Animatable(1f) }
    var glowing by remember { mutableStateOf(emptySet<String>()) }
    var madeBefore by remember { mutableStateOf(made.map { it.atomIds }.toSet()) }
    LaunchedEffect(made) {
        val now = made.map { it.atomIds }.toSet()
        val fresh = now - madeBefore
        madeBefore = now
        if (fresh.isNotEmpty() && !reducedMotion) {
            glowing = fresh.flatten().toSet()
            glow.snapTo(0f)
            glow.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
        }
    }
    val pulse: State<Float> = if (hintAtomIds.isEmpty() || reducedMotion) remember { mutableFloatStateOf(0.9f) } else {
        rememberInfiniteTransition(label = "chamberHint").animateFloat(0.35f, 0.95f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "alpha")
    }

    // --- Swipe --------------------------------------------------------------
    var swipePath by remember { mutableStateOf(emptyList<String>()) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    val haptics = LocalHapticFeedback.current
    val liveNow by rememberUpdatedState(live)
    val canJoinNow by rememberUpdatedState(canJoin)
    val planNow by rememberUpdatedState(planSwipe)
    val onSwipeNow by rememberUpdatedState(onSwipe)
    val onAtomTapNow by rememberUpdatedState(onAtomTap)
    val onBondTapNow by rememberUpdatedState(onBondTap)
    val onOutlineTapNow by rememberUpdatedState(onOutlineTap)
    val recipeNow by rememberUpdatedState(recipe.takeIf { showOutlines })
    val placesNow by rememberUpdatedState(places)

    val measurer = rememberTextMeasurer()
    Canvas(
        Modifier.fillMaxSize()
            // Swipes that start on an atom near the edge shouldn't trigger the system's back gesture.
            .systemGestureExclusion()
            .pointerInput(scale) {
                fun atomAt(p: Offset, slack: Float): String? = liveNow.atoms
                    .mapNotNull { a -> at(a.id)?.let { c -> Triple(a.id, (c - p).getDistance(), radius(a.elementId) + slack) } }
                    .filter { it.second <= it.third }.minByOrNull { it.second }?.first

                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (!canJoinNow) {
                        // Before the spark: tapping an outline loads that molecule, like its card.
                        val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                        val p = up.position / scale
                        recipeNow?.let { r ->
                            r.scene.atoms.firstOrNull { a -> placesNow[a.id]?.let { (it - p).getDistance() <= radius(a.elementId) + 10f } == true }
                        }?.takeIf { hit -> liveNow.atom(hit.id) == null }?.let { onOutlineTapNow(recipeNow!!.slots.getValue(it.id)) }
                        return@awaitEachGesture
                    }
                    val start = down.position / scale
                    val first = atomAt(start, slack = 12f)
                    down.consume()
                    val pending = mutableListOf<SceneBond>()
                    var refusal: String? = null
                    var moved = false
                    var last = start

                    /** Joins [hit] to the end of the swipe; [ending] = the finger lifts on it. */
                    fun reach(hit: String, ending: Boolean) {
                        val from = swipePath.last()
                        if (hit == from) return
                        when (val join = planNow(pending, from, hit)) {
                            is ReactionChamber.Join.NewBond -> if (join.fits || ending) {
                                pending += SceneBond(UUID.randomUUID().toString(), from, hit, join.type)
                                swipePath = swipePath + hit
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            ReactionChamber.Join.Passed -> swipePath = swipePath + hit
                            is ReactionChamber.Join.Refused -> if (ending) refusal = join.explanation
                        }
                    }
                    try {
                        if (first != null) {
                            finger = start
                            swipePath = listOf(first)
                        }
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                            val now = change.position / scale
                            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                            if (first != null && moved) {
                                // Walk the segment so a quick flick can't jump over an atom.
                                val steps = ceil((now - last).getDistance() / 8f).toInt().coerceAtLeast(1)
                                for (i in 1..steps) {
                                    // Grazing an atom's rim on the way past doesn't count.
                                    atomAt(last + (now - last) * (i / steps.toFloat()), slack = -5f)?.let { reach(it, ending = false) }
                                }
                                if (!change.pressed) atomAt(now, slack = 8f)?.let { reach(it, ending = true) }
                                finger = now
                            }
                            last = now
                            change.consume()
                            if (!change.pressed) break
                        }
                    } finally {
                        swipePath = emptyList()
                    }
                    when {
                        moved -> if (first != null) onSwipeNow(pending, refusal)
                        else -> {
                            val bond = liveNow.bondAt(start, ::at, ::radius)
                            if (bond != null) onBondTapNow(bond.id) else if (first != null) onAtomTapNow(first)
                        }
                    }
                }
            },
    ) {
        val shake = if (reducedMotion) 0f else heat.value * 3f
        val atoms = live.atoms.mapIndexedNotNull { i, a ->
            val p = at(a.id) ?: return@mapIndexedNotNull null
            // The phase comes from the hold progress itself, so no extra clock is needed.
            a.copy(x = p.x + sin(heat.value * 90f + i * 2f) * shake, y = p.y + cos(heat.value * 80f + i) * shake)
        }
        val byId = atoms.associateBy { it.id }
        withTransform({ scale(scale, scale, Offset.Zero) }) {
            // Outlines stay under the molecules while they fly in, and go when the shaking starts.
            if (recipe != null && showOutlines && heat.value == 0f) {
                for (b in recipe.scene.bonds) {
                    val a = places[b.atomAId] ?: continue
                    val c = places[b.atomBId] ?: continue
                    drawLine(OutlineBond, a, c, strokeWidth = 8f)
                }
                for (a in recipe.scene.atoms) places[a.id]?.let { drawAtomOutline(it, radius(a.elementId) - 1f, a.elementId, elementFor(a.elementId)?.tokenColor() ?: Color.Gray, measurer) }
            }
            if (burst.value < 1f) drawBurst(Offset(width / 2, height / 2), minOf(width, height) / 2 - 12f, burst.value)
            if (glow.value < 1f) {
                val group = atoms.filter { it.id in glowing }
                if (group.isNotEmpty()) {
                    val c = Offset(group.map { it.x }.average().toFloat(), group.map { it.y }.average().toFloat())
                    drawCircle(MadeGreen, 60f + 50f * glow.value, c, alpha = 1f - glow.value, style = Stroke(8f * (1f - glow.value) + 0.5f))
                }
            }
            val path = swipePath.mapNotNull { byId[it] }.map { Offset(it.x, it.y) }
            if (path.isNotEmpty()) (path + finger).zipWithNext { a, b -> drawLine(Amber, a, b, strokeWidth = 14f, cap = StrokeCap.Round, alpha = 0.75f) }

            for (b in live.bonds) {
                val a = byId[b.atomAId] ?: continue
                val c = byId[b.atomBId] ?: continue
                drawBond(b, a, c, elementFor(a.elementId)?.tokenColor(), elementFor(c.elementId)?.tokenColor(), selected = false)
            }
            for (a in atoms) {
                val r = radius(a.elementId)
                val c = Offset(a.x, a.y)
                if (a.id in hintAtomIds) drawCircle(Amber, r + 8f, c, alpha = pulse.value, style = Stroke(4f))
                if (a.id in swipePath) drawCircle(Amber, r + 6f, c, style = Stroke(4f))
                drawAtom(a, elementFor(a.elementId), selected = a.id == selectedAtomId, textMeasurer = measurer)
            }
        }
    }

    // TalkBack: one node per atom; double-tap one, then another, to join them.
    if (canJoin) for (atom in live.atoms) {
        val center = targets[atom.id] ?: continue
        val element = elementFor(atom.elementId)
        val bonds = live.bonds.count { it.atomAId == atom.id || it.atomBId == atom.id }
        val label = pluralStringResource(
            R.plurals.canvas_a11y_atom_aria, bonds,
            element?.name ?: atom.elementId, center.x.toInt().toString(), center.y.toInt().toString(), bonds.toString(),
        )
        val half = maxOf(radius(atom.elementId), 24f / zoom) * zoom
        Box(
            Modifier.offset((center.x * zoom - half).dp, (center.y * zoom - half).dp).size((half * 2).dp).semantics {
                contentDescription = label
                selected = atom.id == selectedAtomId
                onClick { onAtomTap(atom.id); true }
            },
        )
    }
}

private val OutlineBond = Color(0xFFD5E3DA)

/** An empty place for an atom: dashed ring in the element's colour with its symbol. */
internal fun DrawScope.drawAtomOutline(center: Offset, radius: Float, symbol: String, color: Color, measurer: TextMeasurer) {
    drawCircle(Color.White, radius, center)
    drawCircle(
        color, radius, center, alpha = 0.7f,
        style = Stroke(radius * 0.09f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(radius * 0.24f, radius * 0.2f))),
    )
    val label = measurer.measure(symbol, TextStyle(color = lerp(color, Color.Black, 0.25f), fontSize = (radius * 0.62f).toSp(), fontWeight = FontWeight.Bold))
    drawText(label, topLeft = center - Offset(label.size.width / 2f, label.size.height / 2f))
}

private fun DrawScope.drawBurst(center: Offset, reach: Float, p: Float) {
    drawCircle(Amber, 30f + (reach - 30f) * p, center, alpha = (1f - p) * 0.8f, style = Stroke(22f * (1f - p) + 0.5f))
    repeat(16) { i ->
        val angle = i * 137.5f * PI.toFloat() / 180f
        val r = (reach * 0.35f + (i * 37 % 100) / 100f * reach * 0.6f) * p
        drawCircle(Amber, 6f * (1f - p), center + Offset(cos(angle) * r, sin(angle) * r))
    }
}
