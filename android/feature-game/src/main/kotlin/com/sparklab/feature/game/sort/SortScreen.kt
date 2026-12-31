package com.sparklab.feature.game.sort

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.RestartAlt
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sparklab.core.ui.R
import com.sparklab.core.ui.components.MoleculePreview
import com.sparklab.core.ui.theme.LocalReducedMotion
import com.sparklab.core.ui.theme.TouchTargets
import com.sparklab.engine.content.ContentBundle
import com.sparklab.engine.model.Mission
import com.sparklab.engine.model.Molecule
import com.sparklab.feature.game.FeedbackToast
import com.sparklab.feature.game.GameUiState
import com.sparklab.feature.game.GameViewModel
import com.sparklab.feature.game.HintPanel
import com.sparklab.feature.game.SortState
import kotlinx.coroutines.launch

/** The two groups: left and right, so a swipe has an obvious meaning. Both are dark enough for white text. */
private val BinColors = listOf(Color(0xFFB45309), Color(0xFF0369A1))

/**
 * A sorting mission: one card at a time, swiped (or tapped) into one of two
 * groups. When the pile is empty both groups are shown, and Check sends the
 * misplaced cards back to the pile.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SortScreen(state: GameUiState, sort: SortState, mission: Mission, content: ContentBundle, title: String, brief: String, onBack: () -> Unit, viewModel: GameViewModel) {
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
                    IconButton(onClick = viewModel::undoSort, enabled = sort.answers.isNotEmpty()) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.game_undo))
                    }
                    IconButton(onClick = viewModel::resetSort, enabled = sort.answers.isNotEmpty()) {
                        Icon(Icons.Filled.RestartAlt, contentDescription = stringResource(R.string.game_reset))
                    }
                },
            )
        },
    ) { padding ->
        val current = sort.current?.let(content::moleculeById)
        val messages: @Composable () -> Unit = {
            state.hint?.let { HintPanel(it, viewModel::dismissHint, Modifier.padding(bottom = 8.dp)) }
            state.feedback?.let { FeedbackToast(it, viewModel::dismissFeedback, Modifier.fillMaxWidth().padding(bottom = 8.dp)) }
            if (state.isGuest) Text(
                stringResource(R.string.android_guest_not_saved), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        val story: @Composable () -> Unit = {
            if (sort.answers.isEmpty()) Text(brief, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 4.dp).padding(bottom = 8.dp))
        }
        val controls: @Composable () -> Unit = {
            if (current != null) BinButtons(mission, sort, viewModel::sortCard)
            else Button(viewModel::checkSort, enabled = state.completion == null, modifier = Modifier.fillMaxWidth().heightIn(min = TouchTargets.Primary)) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.game_check), style = MaterialTheme.typography.titleMedium)
            }
        }
        val main: @Composable (Modifier) -> Unit = { m ->
            if (current != null) key(current.moleculeId, sort.answers.size) { SwipeCard(current, sort, mission, content, viewModel::sortCard, m) }
            else Groups(mission, sort, content, viewModel::returnCard, m)
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp)) {
            if (maxHeight < 480.dp && maxWidth > maxHeight) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    main(Modifier.weight(1f).fillMaxHeight().padding(bottom = 12.dp))
                    Column(Modifier.width(300.dp).fillMaxHeight().verticalScroll(rememberScrollState())) {
                        messages()
                        story()
                        controls()
                    }
                }
            } else {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    messages()
                    story()
                    main(Modifier.weight(1f).widthIn(max = 560.dp).fillMaxWidth())
                    Box(Modifier.widthIn(max = 560.dp).padding(vertical = 12.dp)) { controls() }
                }
            }
        }
    }
}

@Composable
private fun BinButtons(mission: Mission, sort: SortState, onSort: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        mission.bins.forEachIndexed { i, bin ->
            Button(
                onClick = { onSort(i) },
                colors = ButtonDefaults.buttonColors(containerColor = BinColors[i % 2], contentColor = Color.White),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.weight(1f).heightIn(min = 72.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (i == 0) "← ${bin.name}" else "${bin.name} →", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text("${sort.answers.count { it.value == i }}", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/** The top card of the pile. Let go past a quarter of its width and it flies into that group. */
@Composable
private fun SwipeCard(molecule: Molecule, sort: SortState, mission: Mission, content: ContentBundle, onSort: (Int) -> Unit, modifier: Modifier) {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalReducedMotion.current
    val sortNow by rememberUpdatedState(onSort)
    // The finger is followed here, not on the card: the card moves under it.
    val swipe = Modifier.pointerInput(Unit) {
        detectHorizontalDragGestures(
            onDragEnd = {
                val bin = if (offset.value < 0) 0 else 1
                if (kotlin.math.abs(offset.value) < size.width / 4f) scope.launch { offset.animateTo(0f) }
                else scope.launch {
                    if (!reducedMotion) offset.animateTo(size.width * (if (bin == 0) -1.4f else 1.4f), tween(160))
                    sortNow(bin)
                }
            },
            onDragCancel = { scope.launch { offset.animateTo(0f) } },
        ) { change, by ->
            change.consume()
            scope.launch { offset.snapTo(offset.value + by) }
        }
    }
    Box(modifier.then(swipe), contentAlignment = Alignment.Center) {
        val lean = offset.value
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(if (lean == 0f) 2.dp else 4.dp, if (lean == 0f) MaterialTheme.colorScheme.outlineVariant else BinColors[if (lean < 0) 0 else 1]),
            shadowElevation = 4.dp,
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 4.dp)
                .graphicsLayer { translationX = offset.value; rotationZ = offset.value / size.width * 8f },
        ) {
            Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    stringResource(R.string.android_sort_progress, sort.answers.size + 1, mission.bins.sumOf { it.moleculeIds.size }),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MoleculePreview(molecule, content::elementBySymbol, Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp))
                Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(molecule.displayName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    molecule.synonyms.firstOrNull()?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}

/** Everything sorted: both groups to look over. Tapping a name puts its card back on the pile. */
@Composable
private fun Groups(mission: Mission, sort: SortState, content: ContentBundle, onReturn: (String) -> Unit, modifier: Modifier) {
    Column(modifier.verticalScroll(rememberScrollState())) {
        Text(stringResource(R.string.android_sort_review), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 4.dp).padding(bottom = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            mission.bins.forEachIndexed { i, bin ->
                val color = BinColors[i % 2]
                Column(
                    Modifier.weight(1f).background(color.copy(alpha = 0.12f), RoundedCornerShape(20.dp)).padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val here = sort.answers.filterValues { it == i }.keys
                    Text("${bin.name} (${here.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = color, modifier = Modifier.padding(4.dp))
                    for (id in here) {
                        val name = content.moleculeById(id)?.displayName ?: id
                        val label = stringResource(R.string.android_sort_return_aria, name)
                        Surface(
                            onClick = { onReturn(id) }, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, color), modifier = Modifier.fillMaxWidth().heightIn(min = TouchTargets.Min).semantics { contentDescription = label },
                        ) {
                            Box(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
                                Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}
