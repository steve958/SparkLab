package com.sparklab.feature.progress

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sparklab.core.ui.R
import com.sparklab.core.ui.components.LoadingBox
import com.sparklab.core.ui.components.MoleculePreview
import com.sparklab.core.ui.components.SparkScreen
import com.sparklab.core.ui.theme.TouchTargets
import com.sparklab.engine.content.ContentBundle
import com.sparklab.engine.content.ContentLocalizer
import com.sparklab.engine.game.MissionValidator
import com.sparklab.engine.game.Progression
import com.sparklab.engine.game.Progression.MasteryStatus
import com.sparklab.engine.model.MasteryPhase
import com.sparklab.engine.model.Mission
import com.sparklab.engine.model.MissionObjectiveType
import com.sparklab.engine.model.MissionProgress
import com.sparklab.engine.model.World
import com.sparklab.engine.model.WorldMasteryCheck

/**
 * One world's missions: locks from prerequisites, stars, "Next up", target
 * molecule previews and the pre/post mastery check. Port of
 * components/MissionBrowser.tsx.
 *
 * Android difference: a locked mission shows "Complete … to unlock" as
 * visible text (the web only has a hover tooltip, which touch screens can't show).
 */
@Composable
fun MissionBrowserScreen(
    worldId: String,
    localizer: ContentLocalizer,
    onPlayMission: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: WorldsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val content = state.content
    val world = content?.worldById(worldId)
    SparkScreen(title = world?.let(localizer::worldName) ?: stringResource(R.string.worlds_back_to_worlds), onBack = onBack) { padding ->
        if (state.loading || content == null) {
            LoadingBox(Modifier.padding(padding))
            return@SparkScreen
        }
        if (world == null) {
            Column(Modifier.fillMaxSize().padding(padding).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.worlds_world_not_found))
                TextButton(onClick = onBack) { Text(stringResource(R.string.worlds_back_to_worlds)) }
            }
            return@SparkScreen
        }
        val missions = Progression.worldMissions(worldId, content.missions)
        val stats = Progression.worldStats(world, content.missions, state.progress)
        val nextUp = Progression.nextUpMission(missions, state.progress)?.missionId
        val check = content.masteryCheckFor(worldId)
        var openPhase by rememberSaveable { mutableStateOf<MasteryPhase?>(null) }

        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Text(localizer.worldDescription(world), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (check != null && state.profile != null) {
                item { MasteryCard(Progression.masteryStatus(worldId, stats, state.mastery), onTake = { openPhase = it }) }
            }
            itemsIndexed(missions, key = { _, m -> m.missionId }) { index, mission ->
                MissionCard(
                    index = index,
                    mission = mission,
                    content = content,
                    progress = state.progress,
                    isNextUp = mission.missionId == nextUp,
                    localizer = localizer,
                    onPlay = { onPlayMission(mission.missionId) },
                )
            }
        }

        val phase = openPhase
        if (check != null && phase != null) {
            MasteryCheckDialog(
                world = world,
                check = check,
                phase = phase,
                localizer = localizer,
                onCancel = { openPhase = null },
                onFinish = { correct ->
                    viewModel.recordMastery(worldId, phase, correct, (if (phase == MasteryPhase.PRE) check.pre else check.post).size)
                    openPhase = null
                },
            )
        }
    }
}

@Composable
private fun MasteryCard(status: MasteryStatus, onTake: (MasteryPhase) -> Unit) {
    val (title, desc, takePhase) = when (status) {
        is MasteryStatus.PreAvailable -> Triple(
            stringResource(if (status.started) R.string.mastery_pre_cta_title_started else R.string.mastery_pre_cta_title_first),
            stringResource(if (status.started) R.string.mastery_pre_cta_desc_started else R.string.mastery_pre_cta_desc_first),
            MasteryPhase.PRE,
        )
        is MasteryStatus.PreDone -> Triple(
            stringResource(R.string.mastery_pre_done_title, status.pre.correctCount.toString(), status.pre.totalCount.toString()),
            stringResource(R.string.mastery_pre_done_desc),
            null,
        )
        is MasteryStatus.PostAvailable -> Triple(
            stringResource(R.string.mastery_post_unlocked_title),
            status.pre?.let { stringResource(R.string.mastery_post_unlocked_desc_with_pre, it.correctCount.toString(), it.totalCount.toString()) }
                ?: stringResource(R.string.mastery_post_unlocked_desc),
            MasteryPhase.POST,
        )
        is MasteryStatus.PostDone -> Triple(
            status.pre?.let {
                stringResource(
                    R.string.mastery_post_done_title_with_pre,
                    it.correctCount.toString(), it.totalCount.toString(), status.post.correctCount.toString(), status.post.totalCount.toString(),
                )
            } ?: stringResource(R.string.mastery_post_done_title, status.post.correctCount.toString(), status.post.totalCount.toString()),
            stringResource(R.string.mastery_post_done_desc),
            null,
        )
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFFFFFBEB),
        border = BorderStroke(2.dp, Color(0xFFFDE68A)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Filled.School, contentDescription = null, tint = Color(0xFFB45309))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, color = Color(0xFF78350F))
                Text(desc, style = MaterialTheme.typography.bodySmall, color = Color(0xFF92400E))
            }
            if (takePhase != null) {
                Button(onClick = { onTake(takePhase) }, modifier = Modifier.heightIn(min = TouchTargets.Min)) {
                    Text(stringResource(R.string.mastery_take_it))
                }
            }
        }
    }
}

@Composable
private fun MissionCard(
    index: Int,
    mission: Mission,
    content: ContentBundle,
    progress: List<MissionProgress>,
    isNextUp: Boolean,
    localizer: ContentLocalizer,
    onPlay: () -> Unit,
) {
    val unlocked = Progression.isMissionUnlocked(mission, progress)
    val stars = progress.firstOrNull { it.missionId == mission.missionId }?.stars ?: 0
    val completed = stars > 0
    val target = if (mission.objectiveType == MissionObjectiveType.BUILD_MOLECULE) {
        MissionValidator.requiredMolecules(mission).firstOrNull()?.let(content::moleculeById)
    } else null
    val lockText = if (!unlocked && mission.prerequisites.isNotEmpty()) {
        val titles = mission.prerequisites.mapNotNull { content.missionById(it)?.let(localizer::missionTitle) }.joinToString(", ")
        stringResource(R.string.missions_unlock_tooltip, titles)
    } else null

    Box(Modifier.fillMaxWidth().padding(top = if (isNextUp) 6.dp else 0.dp)) {
        Surface(
            onClick = onPlay,
            enabled = unlocked,
            shape = RoundedCornerShape(16.dp),
            color = if (unlocked) MaterialTheme.colorScheme.surface else Color(0xFFF8FAFC),
            border = BorderStroke(2.dp, if (isNextUp) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val (bg, fg) = when {
                    !unlocked -> Color(0xFFE2E8F0) to Color(0xFF64748B)
                    completed -> Color(0xFFDCFCE7) to Color(0xFF15803D)
                    else -> Color(0xFFE0F2FE) to MaterialTheme.colorScheme.primary
                }
                Box(Modifier.size(40.dp).background(bg, CircleShape), contentAlignment = Alignment.Center) {
                    when {
                        !unlocked -> Icon(Icons.Filled.Lock, contentDescription = stringResource(R.string.missions_locked), tint = fg, modifier = Modifier.size(20.dp))
                        completed -> Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = fg, modifier = Modifier.size(22.dp))
                        else -> Text("${index + 1}", fontWeight = FontWeight.Bold, color = fg)
                    }
                }
                if (target != null && unlocked) {
                    Box(Modifier.size(48.dp).background(Color(0xFFF0F9FF), RoundedCornerShape(10.dp)).border(1.dp, Color(0xFFE0F2FE), RoundedCornerShape(10.dp)).padding(2.dp)) {
                        MoleculePreview(target, content::elementBySymbol, Modifier.fillMaxSize())
                    }
                }
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            localizer.missionTitle(mission),
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                            color = if (unlocked) MaterialTheme.colorScheme.onSurface else Color(0xFF475569),
                        )
                        if (completed) {
                            Spacer(Modifier.size(6.dp))
                            Text(
                                stringResource(R.string.worlds_replay).uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF16A34A),
                                modifier = Modifier.background(Color(0xFFDCFCE7), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                    Text(
                        lockText ?: localizer.missionBrief(mission),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (lockText != null) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        Icon(Icons.Filled.Schedule, contentDescription = null, modifier = Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.size(4.dp))
                        Text(stringResource(R.string.missions_minutes, mission.estimatedMinutes.toString()), style = MaterialTheme.typography.labelSmall)
                        Spacer(Modifier.weight(1f))
                        repeat(3) { i ->
                            Icon(Icons.Filled.Star, contentDescription = null, tint = if (i < stars) Color(0xFFFACC15) else Color(0xFFE2E8F0), modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
        if (isNextUp) {
            Row(
                Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-8).dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                Spacer(Modifier.size(3.dp))
                Text(stringResource(R.string.worlds_next_up), color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * Pre/post multiple-choice quizlet (web MasteryCheckModal). Questions and
 * options use the content translations (content.mastery_checks.*), falling
 * back to the JSON English.
 */
@Composable
private fun MasteryCheckDialog(
    world: World,
    check: WorldMasteryCheck,
    phase: MasteryPhase,
    localizer: ContentLocalizer,
    onCancel: () -> Unit,
    onFinish: (correct: Int) -> Unit,
) {
    val questions = if (phase == MasteryPhase.PRE) check.pre else check.post
    var index by rememberSaveable { mutableIntStateOf(0) }
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    var correctSoFar by rememberSaveable { mutableIntStateOf(0) }
    val q = questions.getOrNull(index) ?: return
    // A new random order for each question; `selected` stays an index into q.options.
    val order = rememberSaveable(index) { q.options.indices.shuffled() }
    val isLast = index == questions.lastIndex
    val phaseLabel = stringResource(if (phase == MasteryPhase.PRE) R.string.mastery_phase_pre else R.string.mastery_phase_post)

    AlertDialog(
        onDismissRequest = {},
        title = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${localizer.worldName(world)} · $phaseLabel".uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onCancel) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.mastery_close)) }
                }
                Text(stringResource(R.string.mastery_question_progress, (index + 1).toString(), questions.size.toString()), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.size(6.dp))
                Text(localizer.masteryQuestion(world.worldId, phase, index, q.question), style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                order.forEach { i ->
                    val option = q.options[i]
                    val answered = selected != null
                    val border = when {
                        !answered -> MaterialTheme.colorScheme.outline
                        i == q.correctIndex -> Color(0xFF22C55E)
                        i == selected -> Color(0xFFF87171)
                        else -> MaterialTheme.colorScheme.outlineVariant
                    }
                    OutlinedButton(
                        onClick = { if (!answered) selected = i },
                        border = BorderStroke(2.dp, border),
                        modifier = Modifier.fillMaxWidth().heightIn(min = TouchTargets.Min),
                    ) { Text(localizer.masteryOption(world.worldId, phase, index, i, option), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start) }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = selected != null,
                onClick = {
                    val newCorrect = correctSoFar + if (selected == q.correctIndex) 1 else 0
                    if (isLast) {
                        onFinish(newCorrect)
                    } else {
                        correctSoFar = newCorrect
                        index += 1
                        selected = null
                    }
                },
            ) { Text(stringResource(if (isLast) R.string.mastery_finish else R.string.mastery_next)) }
        },
    )
}
