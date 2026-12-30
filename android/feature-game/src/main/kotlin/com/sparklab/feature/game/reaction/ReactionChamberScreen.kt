package com.sparklab.feature.game.reaction

import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sparklab.core.ui.R
import com.sparklab.engine.content.ContentBundle
import com.sparklab.engine.game.ReactionChamber
import com.sparklab.engine.model.Reaction
import com.sparklab.engine.model.SceneBond
import com.sparklab.engine.model.SceneState
import com.sparklab.feature.game.FeedbackToast
import com.sparklab.feature.game.GameUiState
import com.sparklab.feature.game.GameViewModel
import com.sparklab.feature.game.HintPanel
import kotlinx.coroutines.launch

private val Amber = Color(0xFFF59E0B)
private val AmberTrack = Color(0xFFFDE68A)
private val AmberDark = Color(0xFFB45309)
private val Ink = Color(0xFF1E293B)
private val Warm = Color(0xFFFEF3C7)

private enum class Phase { LOAD, SPARK, BUILD, DONE }

/**
 * Reaction missions on Android: load whole molecules, hold to break them,
 * then swipe the same atoms into the products. Replaces the web's
 * side-by-side canvas, which left two ~195 dp halves on a phone and made
 * the player build every atom twice. The rules are in [ReactionChamber].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReactionChamberScreen(
    state: GameUiState,
    chamber: ReactionChamber,
    content: ContentBundle,
    title: String,
    brief: String,
    onBack: () -> Unit,
    viewModel: GameViewModel,
) {
    val scene = state.history.scene
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.menu_back)) }
                },
                actions = {
                    IconButton(onClick = viewModel::toggleHint) {
                        BadgedBox(badge = { if (state.hintsUsed > 0) with(LocalDensity.current) { Badge { Text("${state.hintsUsed}", fontSize = 11.dp.toSp(), lineHeight = 14.dp.toSp()) } } }) {
                            Icon(
                                Icons.Filled.Lightbulb, tint = Color(0xFFA16207),
                                contentDescription = stringResource(if (state.hint != null) R.string.game_hide_hint else R.string.game_hint),
                            )
                        }
                    }
                    IconButton(onClick = viewModel::undo, enabled = state.history.canUndo) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.game_undo))
                    }
                    IconButton(onClick = viewModel::reset, enabled = scene.atoms.isNotEmpty()) {
                        Icon(Icons.Filled.RestartAlt, contentDescription = stringResource(R.string.game_reset))
                    }
                },
            )
        },
    ) { padding ->
        ChamberBody(
            state = state,
            chamber = chamber,
            content = content,
            brief = brief,
            actions = remember(viewModel) {
                ChamberActions(
                    load = viewModel::loadMolecule,
                    spark = viewModel::sparkReaction,
                    planSwipe = viewModel::planSwipe,
                    swipe = viewModel::finishSwipe,
                    tapAtom = viewModel::onChamberAtomTap,
                    tapBond = viewModel::breakBond,
                    finish = viewModel::check,
                    dismissHint = viewModel::dismissHint,
                    dismissFeedback = viewModel::dismissFeedback,
                )
            },
            modifier = Modifier.fillMaxSize().padding(padding),
        )
    }
}

internal class ChamberActions(
    val load: (moleculeId: String) -> Unit,
    val spark: () -> Unit,
    val planSwipe: (List<SceneBond>, String, String) -> ReactionChamber.Join,
    val swipe: (List<SceneBond>, String?) -> Unit,
    val tapAtom: (String) -> Unit,
    val tapBond: (String) -> Unit,
    val finish: () -> Unit,
    val dismissHint: () -> Unit = {},
    val dismissFeedback: () -> Unit = {},
)

@Composable
internal fun ChamberBody(state: GameUiState, chamber: ReactionChamber, content: ContentBundle, brief: String, actions: ChamberActions, modifier: Modifier) {
    val scene = state.history.scene
    val live = remember(scene) { chamber.live(scene) }
    val made = remember(scene) { chamber.made(scene) }
    val phase = when {
        chamber.isComplete(scene) -> Phase.DONE
        chamber.isSparked(scene) -> Phase.BUILD
        chamber.isLoaded(scene) -> Phase.SPARK
        else -> Phase.LOAD
    }
    val hold = remember { Animatable(0f) }
    LaunchedEffect(phase) { if (phase != Phase.SPARK) hold.animateTo(0f, tween(600)) }
    var entryX by remember { mutableFloatStateOf(0.5f) }

    val recipe = remember(scene) { if (chamber.isSparked(scene)) null else chamber.recipe(scene) }
    val load: (String) -> Unit = { id ->
        val index = chamber.reaction.reactants.indexOfFirst { it.moleculeId == id }
        entryX = (index + 0.5f) / chamber.reaction.reactants.size
        actions.load(id)
    }

    val vessel: @Composable (Modifier, String?) -> Unit = { m, story ->
        Vessel(phase, state, chamber, content, live, made, recipe, story, load, hold, entryX, actions, m)
    }
    val panel: @Composable (Modifier) -> Unit = { m ->
        Crossfade(phase, m, label = "chamberPanel") { shown ->
            when (shown) {
                Phase.LOAD -> MoleculeCards(chamber, content, chamber.loaded(scene), load)
                Phase.SPARK -> HoldButton(chamber.reaction, hold, actions.spark)
                Phase.BUILD -> ProductShelf(chamber, content, made)
                Phase.DONE -> DoneBanner(chamber.reaction, live.atoms.size, actions.finish)
            }
        }
    }
    val messages: @Composable () -> Unit = {
        // In the layout, not over the chamber: help must never cover the atoms it talks about.
        state.hint?.let { HintPanel(it, actions.dismissHint, Modifier.padding(bottom = 8.dp)) }
        state.feedback?.let { FeedbackToast(it, actions.dismissFeedback, Modifier.fillMaxWidth().padding(bottom = 8.dp)) }
        if (state.isGuest) Text(
            stringResource(R.string.android_guest_not_saved), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp),
        )
    }

    // What the mission is about, until the reaction starts.
    val story: @Composable () -> Unit = {
        if (recipe != null) Text(brief, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 4.dp).padding(bottom = 8.dp))
    }

    BoxWithConstraints(modifier.padding(horizontal = 12.dp)) {
        // The result is mostly text, so its panel grows with the system text size.
        val fontScale = LocalDensity.current.fontScale
        val resultHeight = (PANEL_HEIGHT * (1f + (fontScale - 1f).coerceAtLeast(0f) * 0.9f)).coerceAtMost(maxOf(PANEL_HEIGHT, maxHeight * 0.55f))
        if (maxHeight < 480.dp && maxWidth > maxHeight) {
            // Landscape phone: the chamber keeps the full height, controls move beside it.
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                vessel(Modifier.weight(1f).fillMaxHeight().padding(bottom = 12.dp), null)
                Column(Modifier.width(300.dp).fillMaxHeight().verticalScroll(rememberScrollState())) {
                    Equation(chamber, chamber.loaded(scene), made, Modifier.fillMaxWidth())
                    messages()
                    panel(Modifier.fillMaxWidth().height(if (phase == Phase.DONE) resultHeight else PANEL_HEIGHT).padding(bottom = 12.dp))
                    story()
                }
            }
        } else {
            // Short phones get a lower panel. There, and with very large text, the story takes the outlines' place until the first molecule is in.
            val short = maxHeight < 560.dp
            val panelHeight = if (phase == Phase.DONE) resultHeight else if (short) SHORT_PANEL_HEIGHT else PANEL_HEIGHT
            val storyInside = short || fontScale > 1.5f
            Column(Modifier.fillMaxSize()) {
                Equation(chamber, chamber.loaded(scene), made, Modifier.fillMaxWidth(), compact = short)
                messages()
                if (!storyInside) story()
                vessel(Modifier.weight(1f).fillMaxWidth(), brief.takeIf { storyInside && live.atoms.isEmpty() })
                panel(Modifier.fillMaxWidth().height(panelHeight).padding(vertical = if (short) 8.dp else 12.dp))
            }
        }
    }
}

private val PANEL_HEIGHT = 188.dp
private val SHORT_PANEL_HEIGHT = 136.dp

/** The equation as a progress line: reactants fill as they load, products as they are made. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Equation(chamber: ReactionChamber, loaded: Map<String, Int>, made: List<ReactionChamber.Made>, modifier: Modifier, compact: Boolean = false) {
    val (left, right) = remember(chamber) { ReactionChamber.equationParts(chamber.reaction) }
    val equation = chamber.reaction.equationDisplay
    FlowRow(
        modifier.padding(bottom = 8.dp).semantics(mergeDescendants = true) { contentDescription = equation },
        horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 6.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        chamber.reaction.reactants.forEachIndexed { i, r ->
            if (i > 0) Operator("+")
            EquationChip(left[i], started = loaded[r.moleculeId] == r.coefficient, finished = false, compact)
        }
        Operator("→")
        chamber.reaction.products.forEachIndexed { i, p ->
            if (i > 0) Operator("+")
            val n = made.count { it.moleculeId == p.moleculeId }
            EquationChip(right[i], started = n > 0, finished = n == p.coefficient, compact)
        }
    }
}

@Composable
private fun Operator(text: String) = Text(text, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun EquationChip(text: String, started: Boolean, finished: Boolean, compact: Boolean) {
    val primary = MaterialTheme.colorScheme.primary
    val idle = MaterialTheme.colorScheme.outline
    val shape = RoundedCornerShape(50)
    Box(
        Modifier.clip(shape)
            .background(if (finished) primary else if (started) lerp(primary, Color.White, 0.85f) else MaterialTheme.colorScheme.surface)
            .then(if (started || finished) Modifier.border(2.dp, primary, shape) else Modifier.dashedBorder(idle, 20.dp))
            .padding(horizontal = if (compact) 8.dp else 11.dp, vertical = if (compact) 4.dp else 6.dp),
    ) {
        Text(text, fontSize = if (compact) 15.sp else 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, color = if (finished) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun Vessel(
    phase: Phase, state: GameUiState, chamber: ReactionChamber, content: ContentBundle, live: SceneState, made: List<ReactionChamber.Made>,
    recipe: ReactionChamber.Recipe?, story: String?, onLoad: (moleculeId: String) -> Unit, hold: Animatable<Float, AnimationVector1D>, entryX: Float, actions: ChamberActions, modifier: Modifier,
) {
    val shape = RoundedCornerShape(28.dp)
    val cool = MaterialTheme.colorScheme.primaryContainer
    Box(
        modifier.border(2.dp, lerp(MaterialTheme.colorScheme.primary, Color.White, 0.45f), shape)
            .clip(shape).background(lerp(cool, Warm, hold.value)),
    ) {
        var header by remember { mutableStateOf<Dp?>(null) }
        // The atoms are laid out below the header, so wait until its height is known.
        header?.let { height ->
            ChamberCanvas(
                live = live,
                recipe = recipe,
                showOutlines = story == null,
                headerHeight = height,
                sparked = phase == Phase.BUILD || phase == Phase.DONE,
                complete = phase == Phase.DONE,
                made = made,
                elementFor = content::elementBySymbol,
                selectedAtomId = state.selectedAtomId,
                hintAtomIds = state.hint?.highlightAtomIds.orEmpty(),
                heat = hold.asState(),
                entryX = entryX,
                canJoin = phase == Phase.BUILD,
                planSwipe = actions.planSwipe,
                onSwipe = actions.swipe,
                onAtomTap = actions.tapAtom,
                onBondTap = actions.tapBond,
                onOutlineTap = onLoad,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (story != null) Text(
            story, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.Center).padding(top = header ?: 0.dp).padding(horizontal = 20.dp).verticalScroll(rememberScrollState()),
        )
        val density = LocalDensity.current
        BoxWithConstraints(Modifier.fillMaxWidth().onSizeChanged { header = with(density) { it.height.toDp() } }.padding(horizontal = 16.dp, vertical = 10.dp)) {
            val line: @Composable (Modifier) -> Unit = { m ->
                Text(
                    when (phase) {
                        Phase.LOAD -> stringResource(R.string.android_reaction_fill)
                        Phase.SPARK -> stringResource(R.string.android_reaction_ready)
                        Phase.BUILD -> {
                            val target = remember(state.history.scene) { chamber.nextProduct(state.history.scene) }
                            val letters = target?.let { m -> ReactionChamber.swipeOrder(m).joinToString(", ") { m.allowedBondGraph.nodes[it].elementId } }
                            stringResource(R.string.android_reaction_swipe, letters.orEmpty())
                        }
                        Phase.DONE -> stringResource(R.string.android_reaction_new)
                    },
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    modifier = m.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            val makers = remember(made) { made.flatMapTo(HashSet()) { it.atomIds } }
            val tally: @Composable (Dp) -> Unit = { room ->
                AtomTally(
                    room = room,
                    totals = chamber.reaction.conservationSignature,
                    into = { e -> live.atoms.count { it.elementId == e } },
                    out = { e -> live.atoms.count { it.elementId == e && it.id in makers } },
                    elementFor = content::elementBySymbol,
                )
            }
            val room = maxWidth
            if (room > 440.dp) Row(verticalAlignment = Alignment.CenterVertically) { line(Modifier.weight(1f)); tally(room * 0.6f) }
            else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { line(Modifier.fillMaxWidth()); tally(room) }
        }
    }
}

@Composable
private fun MoleculeCards(chamber: ReactionChamber, content: ContentBundle, loaded: Map<String, Int>, onLoad: (moleculeId: String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        chamber.reaction.reactants.forEachIndexed { i, r ->
            val molecule = chamber.molecule(r.moleculeId)
            val left = r.coefficient - (loaded[r.moleculeId] ?: 0)
            val label = stringResource(R.string.android_reaction_add_aria, molecule.displayName)
            Surface(
                onClick = { onLoad(r.moleculeId) },
                enabled = left > 0,
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(2.dp, if (left > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = label },
            ) {
                Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    MoleculeDrawing(molecule, content::elementBySymbol, Modifier.weight(1f).fillMaxWidth().alpha(if (left > 0) 1f else 0.35f))
                    Text(chamber.formula(r.moleculeId), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (left > 0) stringResource(R.string.android_reaction_tap_to_add, left) else stringResource(R.string.android_reaction_all_in),
                        style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                        color = if (left > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private class Trigger(@param:StringRes val label: Int, val icon: ImageVector)

/** What sets the reaction off, from its conditionTags (the first one we have a picture for). */
private fun trigger(reaction: Reaction): Trigger = reaction.conditionTags.firstNotNullOfOrNull {
    when (it) {
        "spark" -> Trigger(R.string.android_reaction_do_spark, Icons.Filled.Bolt)
        "combustion" -> Trigger(R.string.android_reaction_do_burn, Icons.Filled.LocalFireDepartment)
        "heat" -> Trigger(R.string.android_reaction_do_heat, Icons.Filled.LocalFireDepartment)
        "electrolysis" -> Trigger(R.string.android_reaction_do_electric, Icons.Filled.Power)
        "catalyst" -> Trigger(R.string.android_reaction_do_catalyst, Icons.Filled.Science)
        "aqueous" -> Trigger(R.string.android_reaction_do_mix, Icons.Filled.WaterDrop)
        else -> null
    }
} ?: Trigger(R.string.android_reaction_do_spark, Icons.Filled.Bolt)

/** Press and hold until the ring is full; letting go early winds it back. TalkBack's double-tap skips the hold. */
@Composable
private fun HoldButton(reaction: Reaction, hold: Animatable<Float, AnimationVector1D>, onDone: () -> Unit) {
    val trigger = remember(reaction) { trigger(reaction) }
    val label = stringResource(trigger.label)
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val done by rememberUpdatedState(onDone)
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(
            Modifier.weight(1f, fill = false).heightIn(max = 124.dp).aspectRatio(1f, matchHeightConstraintsFirst = true)
                .semantics { contentDescription = label; role = Role.Button; onClick { done(); true } }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown().consume()
                        var full = false
                        val filling = scope.launch {
                            hold.animateTo(1f, tween(((1f - hold.value) * HOLD_MS).toInt(), easing = LinearEasing))
                            // From here the chamber cools itself down; lifting the finger must not interfere.
                            full = true
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            done()
                        }
                        waitForUpOrCancellation()
                        if (!full) {
                            filling.cancel()
                            scope.launch { hold.animateTo(0f, tween(300)) }
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 8.dp.toPx()
                drawCircle(Amber, size.minDimension / 2 - stroke * 1.4f)
                drawCircle(AmberTrack, size.minDimension / 2 - stroke / 2, style = Stroke(stroke))
                drawArc(
                    AmberDark, -90f, 360f * hold.value, useCenter = false, style = Stroke(stroke, cap = StrokeCap.Round),
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = Size(size.width - stroke, size.height - stroke),
                )
            }
            Icon(trigger.icon, contentDescription = null, tint = Ink, modifier = Modifier.fillMaxSize(0.45f))
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

private const val HOLD_MS = 1200

@Composable
private fun ProductShelf(chamber: ReactionChamber, content: ContentBundle, made: List<ReactionChamber.Made>) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        chamber.reaction.products.forEachIndexed { i, p ->
            val n = made.count { it.moleculeId == p.moleculeId }
            Column(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surface)
                    .dashedBorder(MaterialTheme.colorScheme.outline, 24.dp).padding(8.dp).semantics(mergeDescendants = true) {},
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                MoleculeDrawing(chamber.molecule(p.moleculeId), content::elementBySymbol, Modifier.weight(1f).fillMaxWidth().alpha(if (n > 0) 1f else 0.45f))
                Text(chamber.formula(p.moleculeId), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(R.string.android_reaction_made, n, p.coefficient), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                    color = if (n == p.coefficient) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DoneBanner(reaction: Reaction, atoms: Int, onContinue: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.onPrimary, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                }
                Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                    Text(stringResource(R.string.android_reaction_done_title, atoms), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    val energy = when (reaction.energyChangeLabel) {
                        "exothermic" -> stringResource(R.string.android_reaction_heat_out)
                        "endothermic" -> stringResource(R.string.android_reaction_energy_in)
                        else -> null
                    }
                    Text(listOfNotNull(stringResource(R.string.android_reaction_done_body), energy).joinToString(" "), style = MaterialTheme.typography.bodyMedium)
                }
            }
            Button(
                onClick = onContinue,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onPrimary, contentColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) { Text(stringResource(R.string.game_continue), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        }
    }
}

private fun Modifier.dashedBorder(color: Color, corner: Dp) = drawWithContent {
    drawContent()
    val w = 2.dp.toPx()
    drawRoundRect(
        color, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w), cornerRadius = CornerRadius(corner.toPx() - w / 2),
        style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))),
    )
}
