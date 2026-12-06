package com.sparklab.feature.game

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sparklab.core.ui.R
import com.sparklab.core.ui.components.LoadingBox
import com.sparklab.core.ui.components.PlaceholderScreen
import com.sparklab.core.ui.theme.TouchTargets
import com.sparklab.core.ui.theme.tokenColor
import com.sparklab.engine.chem.countElements
import com.sparklab.engine.content.ContentLocalizer
import com.sparklab.engine.model.Element
import com.sparklab.engine.model.HintAction
import com.sparklab.engine.model.MissionObjectiveType
import com.sparklab.engine.model.SuccessCondition
import com.sparklab.engine.model.ReactionSide
import com.sparklab.feature.game.scene.AtomAccessibilityLayer
import com.sparklab.feature.game.scene.SceneCanvas
import com.sparklab.feature.game.scene.SceneDecorations
import com.sparklab.feature.game.scene.SceneRenderer
import com.sparklab.feature.game.scene.rememberSceneViewState
import kotlin.random.Random

/**
 * Mission screen: port of src/app/game/page.tsx + components/GameHUD.tsx
 * (top bar, element tray, reaction tray + atom ledger, canvas, hint panel,
 * feedback toast, explanation quiz, mission-complete overlay).
 *
 * Not ported yet: rotate-phone nudge.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameScreen(
    missionId: String,
    localizer: ContentLocalizer,
    onBack: () -> Unit,
    onNextMission: (missionId: String) -> Unit,
    sandbox: Boolean = false,
    viewModel: GameViewModel = hiltViewModel(),
) {
    LaunchedEffect(missionId, sandbox) { if (sandbox) viewModel.startSandbox() else viewModel.start(missionId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val content = viewModel.contentOrNull()
    val mission = state.mission

    if (state.missionNotFound) {
        PlaceholderScreen(title = missionId, webSource = "Unknown mission id", onBack = onBack)
        return
    }
    if (state.loading || mission == null || content == null) {
        LoadingBox()
        return
    }

    val view = rememberSceneViewState()
    val density = LocalDensity.current.density
    val scene = state.history.scene

    /** Spawn at the visible centre (reaction missions: centre of the chosen half), with jitter like the web. */
    fun spawn(symbol: String, side: ReactionSide?) {
        val width = view.size.width.toFloat()
        val screen = Offset(
            x = when (side) {
                ReactionSide.REACTANTS -> width * 0.25f
                ReactionSide.PRODUCTS -> width * 0.75f
                null -> width / 2f
            },
            y = view.size.height / 2f,
        )
        val p = view.screenToScene(screen, density)
        // Same jitter as the web (±50 px / zoom). Android addition: retry a few times to avoid
        // landing on top of an existing atom, which makes the one underneath hard to tap.
        val jitter = 100f / view.zoom
        val spread = listOf(1f, 1f, 1.5f, 1.5f, 2f, 2f, 2.5f, 3f)
        val spot = spread.asSequence()
            .map { k -> Offset(p.x + (Random.nextFloat() - 0.5f) * jitter * k, p.y + (Random.nextFloat() - 0.5f) * jitter * k) }
            .firstOrNull { c ->
                val r = SceneRenderer.atomRadius(content.elementBySymbol(symbol))
                scene.atoms.none { (Offset(it.x, it.y) - c).getDistance() < r + SceneRenderer.atomRadius(content.elementBySymbol(it.elementId)) + 8f }
            }
            ?: Offset(p.x + (Random.nextFloat() - 0.5f) * jitter, p.y + (Random.nextFloat() - 0.5f) * jitter)
        viewModel.addAtom(symbol, spot.x, spot.y, side)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (state.sandbox) stringResource(R.string.sandbox_title) else localizer.missionTitle(mission),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.menu_back))
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::undo, enabled = state.history.canUndo) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.game_undo))
                    }
                    IconButton(onClick = viewModel::redo, enabled = state.history.canRedo) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = stringResource(R.string.game_redo))
                    }
                    val hasSelection = state.selectedAtomId != null || state.selectedBondId != null
                    IconButton(onClick = viewModel::deleteSelected, enabled = hasSelection) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = stringResource(if (state.selectedBondId != null) R.string.game_delete_bond else R.string.game_delete_atom),
                        )
                    }
                    IconButton(onClick = viewModel::reset, enabled = scene.atoms.isNotEmpty()) {
                        Icon(Icons.Filled.RestartAlt, contentDescription = stringResource(if (state.sandbox) R.string.sandbox_clear_scene else R.string.game_reset))
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (!state.sandbox) {
                Text(
                    localizer.missionBrief(mission),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
            if (state.isGuest) {
                Text(
                    stringResource(R.string.android_guest_not_saved),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            val elements = mission.allowedElements.mapNotNull(content::elementBySymbol)
            if (state.reactionMode) {
                ConserveBanner()
                Row(Modifier.fillMaxWidth()) {
                    ElementTray(stringResource(R.string.game_reactants), elements, Color(0xFF0369A1), Modifier.weight(1f)) { spawn(it, ReactionSide.REACTANTS) }
                    ElementTray(stringResource(R.string.game_products), elements, Color(0xFF15803D), Modifier.weight(1f)) { spawn(it, ReactionSide.PRODUCTS) }
                }
                AtomLedger(scene.atoms.filter { it.side == ReactionSide.REACTANTS }, scene.atoms.filter { it.side == ReactionSide.PRODUCTS })
            } else {
                ElementTray(stringResource(if (state.sandbox) R.string.sandbox_atoms_label else R.string.game_atoms_label), elements, null, Modifier.fillMaxWidth()) { spawn(it, null) }
            }

            Box(Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer)) {
                SceneCanvas(
                    scene = scene,
                    elementFor = content::elementBySymbol,
                    bondRules = content.bondRules,
                    view = view,
                    decorations = SceneDecorations(
                        selectedAtomId = state.selectedAtomId,
                        selectedBondId = state.selectedBondId,
                        connectionHints = state.connectionHints,
                        hintAtomIds = state.hint?.takeIf { it.action != HintAction.EXPLAIN_CONCEPT }?.highlightAtomIds.orEmpty(),
                        shake = state.shake,
                        reactionZones = state.reactionMode,
                    ),
                    onAtomTap = viewModel::onAtomTap,
                    onAtomMoved = viewModel::onAtomMoved,
                    onBondTap = viewModel::onBondTap,
                    onAtomLongPress = { id, at -> viewModel.onLongPress(ContextTarget.Atom(id, at)) },
                    onBondLongPress = { id, at -> viewModel.onLongPress(ContextTarget.Bond(id, at)) },
                    onBackgroundTap = viewModel::onBackgroundTap,
                    contentDescription = stringResource(R.string.canvas_a11y_scene_summary, scene.atoms.size.toString(), scene.bonds.size.toString()),
                    modifier = Modifier.fillMaxSize(),
                )

                AtomAccessibilityLayer(
                    scene = scene,
                    elementFor = content::elementBySymbol,
                    view = view,
                    selectedAtomId = state.selectedAtomId,
                    onTap = viewModel::onAtomTap,
                    onBondNearest = viewModel::bondToNearest,
                    onNudge = viewModel::nudgeAtom,
                    onDelete = viewModel::deleteAtom,
                    nudgeStep = NUDGE_STEP,
                )

                state.contextMenu?.let { target -> ContextMenu(target, viewModel) }

                state.feedback?.let { feedback ->
                    FeedbackToast(feedback, viewModel::dismissFeedback, Modifier.align(Alignment.TopCenter).padding(12.dp))
                }
                if (state.onboarding && !state.coachmarkDismissed && state.completion == null) {
                    val empty = scene.atoms.isEmpty()
                    Coachmark(
                        text = stringResource(if (empty) R.string.onboarding_coach_empty else R.string.onboarding_coach_has_atom),
                        pointsUp = empty,
                        onDismiss = viewModel::dismissCoachmark,
                        modifier = Modifier.align(if (empty) Alignment.TopCenter else Alignment.BottomCenter).padding(12.dp),
                    )
                }
                // Zoom tutorial (web ZoomTutorialCoachmark): missions only, never on top of the onboarding coachmark.
                val zoomTutorialDismissed by viewModel.zoomTutorialDismissed.collectAsStateWithLifecycle()
                if (!state.sandbox && !state.onboarding && !zoomTutorialDismissed) {
                    LaunchedEffect(Unit) {
                        // Zooming in is the lesson: once past 1.4× the card has done its job.
                        snapshotFlow { view.zoom }.first { it >= ZOOM_TUTORIAL_DONE }
                        viewModel.dismissZoomTutorial()
                    }
                    ZoomTutorialCard(viewModel::dismissZoomTutorial, Modifier.align(Alignment.BottomEnd).padding(12.dp))
                }
                state.hint?.let { hint ->
                    HintPanel(hint, viewModel::dismissHint, Modifier.align(Alignment.BottomCenter).padding(12.dp))
                }
            }

            val selectedElement = state.selectedAtomId?.let(scene::atom)?.let { content.elementBySymbol(it.elementId) }
            // Unique build-molecule targets for "View 3D" (web uniqueTargetMolecules): Salt Water's 3 waters show once.
            val targets3d = remember(mission) {
                if (mission.objectiveType != MissionObjectiveType.BUILD_MOLECULE) emptyList()
                else mission.successConditions.filterIsInstance<SuccessCondition.BuildMolecule>()
                    .mapNotNull { content.moleculeById(it.targetMoleculeId) }.distinctBy { it.moleculeId }
            }
            if (state.sandbox) {
                SandboxBar(selectedElement = selectedElement, onElementInfo = viewModel::openElementDetails, onSave = viewModel::saveCreation)
            } else {
                BottomBar(
                    hintShowing = state.hint != null,
                    hintsUsed = state.hintsUsed,
                    checkEnabled = state.completion == null,
                    selectedElement = selectedElement,
                    has3d = targets3d.isNotEmpty(),
                    onHint = viewModel::toggleHint,
                    onView3d = viewModel::openViewer3d,
                    onElementInfo = viewModel::openElementDetails,
                    onCheck = viewModel::check,
                )
            }
            if (state.viewer3dOpen) {
                Molecule3DDialog(targets3d, content::elementBySymbol, viewModel::closeViewer3d)
            }
            if (state.elementDetailsOpen && selectedElement != null) {
                ElementDetailsDialog(selectedElement, viewModel::closeElementDetails)
            }
        }
    }

    state.quiz?.let { QuizDialog(it, viewModel::answerQuiz) }
    state.completion?.let { completion ->
        CompletionDialog(
            completion = completion,
            worldName = content.worldById(completion.worldId)?.let(localizer::worldName).orEmpty(),
            onNext = { completion.nextMissionId?.let(onNextMission) },
            onDone = onBack,
        )
    }
}

@Composable
private fun ConserveBanner() {
    Text(
        text = stringResource(R.string.game_conserve_atoms_label) + " " + stringResource(R.string.game_conserve_atoms_short_after),
        style = MaterialTheme.typography.labelMedium,
        color = Color(0xFF78350F),
        modifier = Modifier.fillMaxWidth().background(Color(0xFFFFFBEB)).padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

/** The element tray: one chip per allowed element. [tint] labels the reaction side. */
@Composable
private fun ElementTray(label: String, elements: List<Element>, tint: Color?, modifier: Modifier, onAdd: (String) -> Unit) {
    Row(
        modifier.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = tint ?: MaterialTheme.colorScheme.onSurfaceVariant)
        for (element in elements) {
            val addLabel = if (tint == null) stringResource(R.string.game_add_atom_aria, element.name)
            else stringResource(R.string.game_add_atom_to_side_aria, element.name, label)
            OutlinedButton(
                onClick = { onAdd(element.symbol) },
                modifier = Modifier.heightIn(min = TouchTargets.Min).semantics { this.contentDescription = addLabel },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp),
            ) {
                Box(Modifier.size(14.dp).background(element.tokenColor(), CircleShape))
                Spacer(Modifier.width(6.dp))
                Text(element.symbol, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Per-element counts on each side plus Balanced / Not Balanced (web AtomLedger). */
@Composable
private fun AtomLedger(reactants: List<com.sparklab.engine.model.SceneAtom>, products: List<com.sparklab.engine.model.SceneAtom>) {
    val left = countElements(reactants)
    val right = countElements(products)
    val symbols = (left.keys + right.keys).sorted()
    val balanced = symbols.isNotEmpty() && left == right
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (s in symbols) Text("$s ${left[s] ?: 0} → ${right[s] ?: 0}", style = MaterialTheme.typography.labelMedium)
        }
        if (symbols.isNotEmpty()) {
            Text(
                stringResource(if (balanced) R.string.game_conserved else R.string.game_not_conserved),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (balanced) Color(0xFF15803D) else Color(0xFFB45309),
            )
        }
    }
}

@Composable
private fun ContextMenu(target: ContextTarget, viewModel: GameViewModel) {
    Box(Modifier.offset { IntOffset(target.anchor.x.toInt(), target.anchor.y.toInt()) }) {
        DropdownMenu(expanded = true, onDismissRequest = viewModel::dismissContextMenu) {
            when (target) {
                is ContextTarget.Atom -> DropdownMenuItem(
                    text = { Text(stringResource(R.string.game_delete_atom)) },
                    leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                    onClick = { viewModel.deleteAtom(target.atomId) },
                )
                is ContextTarget.Bond -> DropdownMenuItem(
                    text = { Text(stringResource(R.string.game_delete_bond)) },
                    leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                    onClick = { viewModel.deleteBond(target.bondId) },
                )
            }
        }
    }
}

@Composable
private fun FeedbackToast(feedback: Feedback, onDismiss: () -> Unit, modifier: Modifier) {
    val color = when (feedback.type) {
        FeedbackType.SUCCESS -> MaterialTheme.colorScheme.primary
        FeedbackType.ERROR -> MaterialTheme.colorScheme.error
        FeedbackType.INFO -> Color(0xFF0369A1)
    }
    Surface(color = color, contentColor = Color.White, shape = RoundedCornerShape(12.dp), shadowElevation = 4.dp, modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(feedback.text.resolve(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f, fill = false))
            IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.game_dismiss_feedback)) }
        }
    }
}

/** Hint bubble; the "show me" tier gets the stronger amber treatment, like the web. */
@Composable
private fun HintPanel(hint: HintUi, onDismiss: () -> Unit, modifier: Modifier) {
    val showMe = hint.action == HintAction.SHOW_ME
    Surface(
        color = if (showMe) Color(0xFFFEF3C7) else Color(0xFFFEFCE8),
        shape = RoundedCornerShape(12.dp),
        shadowElevation = 4.dp,
        modifier = modifier.fillMaxWidth().border(1.dp, if (showMe) Color(0xFFFCD34D) else Color(0xFFFEF08A), RoundedCornerShape(12.dp)).semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Filled.Lightbulb, contentDescription = null, tint = Color(0xFFCA8A04), modifier = Modifier.padding(top = 2.dp))
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                if (showMe) Text(stringResource(R.string.game_show_me), fontWeight = FontWeight.Bold, color = Color(0xFF92400E), style = MaterialTheme.typography.labelLarge)
                Text(hint.text, style = MaterialTheme.typography.bodyMedium, color = Color(0xFF713F12))
            }
            IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.game_dismiss_hint)) }
        }
    }
}

@Composable
private fun BottomBar(
    hintShowing: Boolean,
    hintsUsed: Int,
    checkEnabled: Boolean,
    selectedElement: Element?,
    has3d: Boolean,
    onHint: () -> Unit,
    onView3d: () -> Unit,
    onElementInfo: () -> Unit,
    onCheck: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BadgedBox(badge = { if (hintsUsed > 0) Badge { Text("$hintsUsed") } }) {
                FilledTonalButton(onClick = onHint, modifier = Modifier.heightIn(min = TouchTargets.Min)) {
                    Icon(Icons.Filled.Lightbulb, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(if (hintShowing) R.string.game_hide_hint else R.string.game_hint))
                }
            }
            if (has3d) {
                FilledTonalButton(
                    onClick = onView3d,
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color(0xFFE0F2FE), contentColor = Color(0xFF0369A1)),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.heightIn(min = TouchTargets.Min),
                ) {
                    Icon(Icons.Filled.ViewInAr, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.game_view_3d), maxLines = 1)
                }
            }
            selectedElement?.let { ElementInfoButton(it, onElementInfo, Modifier.weight(1f, fill = false)) }
        }
        Spacer(Modifier.width(8.dp))
        Button(onClick = onCheck, enabled = checkEnabled, modifier = Modifier.heightIn(min = TouchTargets.Primary)) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.game_check), style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** Explanation quiz for the 3rd star (web ExplanationQuizModal). Quiz text is English, as on the web. */
@Composable
private fun QuizDialog(pending: PendingQuiz, onAnswer: (Boolean) -> Unit) {
    var selected by remember(pending) { mutableStateOf<Int?>(null) }
    val quiz = pending.quiz
    AlertDialog(
        onDismissRequest = {},
        title = {
            Column {
                Text(stringResource(R.string.explanation_quiz_intro), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(quiz.question, style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                quiz.options.forEachIndexed { i, option ->
                    val answered = selected != null
                    val border = when {
                        !answered -> MaterialTheme.colorScheme.outline
                        i == quiz.correctIndex -> Color(0xFF22C55E)
                        i == selected -> Color(0xFFF87171)
                        else -> MaterialTheme.colorScheme.outlineVariant
                    }
                    OutlinedButton(
                        onClick = { if (!answered) selected = i },
                        modifier = Modifier.fillMaxWidth().heightIn(min = TouchTargets.Min),
                        border = androidx.compose.foundation.BorderStroke(2.dp, border),
                    ) { Text(option, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start) }
                }
                selected?.let { choice ->
                    val correct = choice == quiz.correctIndex
                    Surface(color = if (correct) Color(0xFFF0FDF4) else Color(0xFFFFFBEB), shape = RoundedCornerShape(10.dp)) {
                        Column(Modifier.padding(10.dp)) {
                            Text(stringResource(if (correct) R.string.explanation_quiz_correct else R.string.explanation_quiz_wrong), fontWeight = FontWeight.SemiBold)
                            Text(pending.explanationText, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { selected?.let { onAnswer(it == quiz.correctIndex) } }, enabled = selected != null) {
                Text(stringResource(R.string.explanation_quiz_continue))
            }
        },
    )
}

/** Mission-complete overlay (web GameHUD): achievement chip, stars, world progress, next mission. */
@Composable
private fun CompletionDialog(completion: Completion, worldName: String, onNext: () -> Unit, onDone: () -> Unit) {
    val stars = completion.stars
    val before = completion.previousBestStars
    val chip = when {
        stars <= 0 -> null
        before == 0 -> R.string.game_first_clear
        stars > before -> R.string.game_new_best
        stars == 3 && before == 3 -> R.string.game_mastered_badge
        else -> null
    }
    val starMessage = when (stars) {
        0 -> R.string.missions_star_0
        1 -> R.string.missions_star_1
        2 -> R.string.missions_star_2
        else -> R.string.missions_star_3
    }
    // A full-window dialog rather than AlertDialog, so the confetti can burst across the whole screen (web overlay).
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = false, dismissOnClickOutside = false),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 6.dp,
                modifier = Modifier.padding(24.dp).widthIn(max = 560.dp),
            ) {
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    chip?.let {
                        Text(
                            stringResource(it).uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF854D0E),
                            modifier = Modifier.background(Color(0xFFFEF9C3), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                    Text(
                        stringResource(R.string.game_mission_complete),
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(stringResource(starMessage), textAlign = TextAlign.Center)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(3) { i ->
                            Icon(Icons.Filled.Star, contentDescription = null, tint = if (i < stars) Color(0xFFFACC15) else Color(0xFFE2E8F0), modifier = Modifier.size(44.dp))
                        }
                    }
                    if (completion.worldTotal > 0) {
                        Text(
                            stringResource(R.string.game_world_perfect, worldName, completion.worldPerfect.toString(), completion.worldTotal.toString()),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    for (badge in completion.newBadges) {
                        Text("🏅 ${badge.title}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    }
                    Text(completion.explanationText, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        Modifier.fillMaxWidth().padding(top = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = onDone) {
                            Text(stringResource(if (completion.nextMissionId != null) R.string.game_back_to_world else R.string.game_continue))
                        }
                        if (completion.nextMissionId != null) {
                            Button(onClick = onNext) { Text(stringResource(R.string.game_next_mission)) }
                        }
                    }
                }
            }
            // Over the card, as on the web (behind it the card hid most of the burst on phones). Canvas
            // drawing takes no input, so the buttons stay tappable. Only on a win, and never with reduced motion.
            if (stars > 0) MissionConfetti(Modifier.fillMaxSize())
        }
    }
}

/**
 * First-run guidance chip (web OnboardingCoachmark): anchored under the tray
 * while the canvas is empty ("tap the H button up here"), then above the
 * bottom bar ("now tap Check below"). Announced politely to TalkBack.
 */
@Composable
private fun Coachmark(text: String, pointsUp: Boolean, onDismiss: () -> Unit, modifier: Modifier) {
    Column(modifier.widthIn(max = 420.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (pointsUp) Text("▲", color = MaterialTheme.colorScheme.primary)
        Surface(
            color = MaterialTheme.colorScheme.primary,
            contentColor = Color.White,
            shape = RoundedCornerShape(16.dp),
            shadowElevation = 6.dp,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("👋", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    TextButton(
                        onClick = onDismiss,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                        colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = Color.White.copy(alpha = 0.85f)),
                    ) { Text(stringResource(R.string.onboarding_coach_dismiss), style = MaterialTheme.typography.labelMedium) }
                }
            }
        }
        if (!pointsUp) Text("▼", color = MaterialTheme.colorScheme.primary)
    }
}

/**
 * Element info for the selected atom (web GameHUD's violet pill): opens
 * [ElementDetailsDialog]. Shown only while an atom is selected.
 */
@Composable
private fun ElementInfoButton(element: Element, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.game_show_element_details, element.name)
    FilledTonalButton(
        onClick = onClick,
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color(0xFFEDE9FE), contentColor = Color(0xFF6D28D9)),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
        modifier = modifier.heightIn(min = TouchTargets.Min).semantics { contentDescription = description },
    ) {
        Icon(Icons.Filled.Info, contentDescription = null)
        Spacer(Modifier.width(6.dp))
        Text(element.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Sandbox bottom bar: "Save creation" (web sandbox page). Android also
 * offers element info for the selected atom here, since the sandbox reuses
 * the mission screen.
 */
@Composable
private fun SandboxBar(selectedElement: Element?, onElementInfo: () -> Unit, onSave: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            selectedElement?.let { ElementInfoButton(it, onElementInfo) }
        }
        Spacer(Modifier.width(8.dp))
        Button(onClick = onSave, modifier = Modifier.heightIn(min = TouchTargets.Primary)) {
            Icon(Icons.Filled.Save, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.sandbox_save_creation), style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** Zoom at which the zoom tutorial counts as learned (web ZOOM_DISMISS_THRESHOLD). */
private const val ZOOM_TUTORIAL_DONE = 1.4f
