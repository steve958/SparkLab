package com.sparklab.feature.progress

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sparklab.core.ui.R
import com.sparklab.core.ui.components.LoadingBox
import com.sparklab.core.ui.components.SparkScreen
import com.sparklab.core.ui.theme.parseHexColor
import com.sparklab.engine.content.ContentLocalizer
import com.sparklab.engine.game.Progression
import com.sparklab.engine.model.World

/** Web WORLD_ICON (Lucide FlaskRound / FlaskConical / Flame), Material equivalents. */
private fun worldIcon(worldId: String): ImageVector = when (worldId) {
    "foundations" -> Icons.Outlined.Science
    "reactions" -> Icons.Filled.LocalFireDepartment
    "advanced" -> Icons.Filled.Hub
    "amino" -> Icons.Filled.Link
    else -> Icons.Filled.Science
}

internal fun World.color(): Color = parseHexColor(themeColor) ?: Color(0xFF15803D)

/**
 * The schematic world map: one node per world, connected top to bottom,
 * with the theme colour, mission and star progress and a "Start here" /
 * "Continue" / "Mastered" chip. Port of components/WorldMap.tsx (its
 * stacked mobile layout).
 */
@Composable
fun WorldMapScreen(
    localizer: ContentLocalizer,
    onOpenWorld: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: WorldsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SparkScreen(title = stringResource(R.string.worlds_title), onBack = onBack) { padding ->
        val content = state.content
        if (state.loading || content == null) {
            LoadingBox(Modifier.padding(padding))
            return@SparkScreen
        }
        val stats = content.worlds.map { Progression.worldStats(it, content.missions, state.progress) }
        val nextUp = Progression.nextUpWorldIndex(stats)
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.worlds_subtitle), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                Spacer(Modifier.height(20.dp))
                content.worlds.forEachIndexed { i, world ->
                    WorldNode(world, stats[i], isNextUp = i == nextUp, localizer = localizer) { onOpenWorld(world.worldId) }
                    if (i < content.worlds.lastIndex) Connector(active = stats[i].isStarted, color = world.color())
                }
            }
        }
    }
}

@Composable
private fun WorldNode(world: World, stat: Progression.WorldStats, isNextUp: Boolean, localizer: ContentLocalizer, onClick: () -> Unit) {
    val name = localizer.worldName(world)
    val openLabel = stringResource(R.string.worlds_open_aria, name, stat.completed.toString(), stat.total.toString())
    val border = when {
        isNextUp -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        stat.isMastered -> BorderStroke(2.dp, Color(0xFFBBF7D0))
        else -> BorderStroke(2.dp, MaterialTheme.colorScheme.outlineVariant)
    }
    Box(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(18.dp),
            border = border,
            color = if (stat.isMastered && !isNextUp) Color(0xFFF0FDF4) else MaterialTheme.colorScheme.surface,
            shadowElevation = if (isNextUp) 2.dp else 0.dp,
            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = openLabel },
        ) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(56.dp).background(world.color(), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(worldIcon(world.worldId), contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
                }
                Column(Modifier.weight(1f).clearAndSetSemantics {}) {
                    Text(name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text(localizer.worldDescription(world), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LinearProgressIndicator(
                            progress = { if (stat.total > 0) stat.completed.toFloat() / stat.total else 0f },
                            color = world.color(),
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            drawStopIndicator = {},
                            modifier = Modifier.weight(1f).height(8.dp),
                        )
                        Text("${stat.completed}/${stat.total}", style = MaterialTheme.typography.labelSmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        Icon(Icons.Filled.Star, contentDescription = null, tint = Color(0xFFFACC15), modifier = Modifier.size(14.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("${stat.totalStars}/${stat.maxStars}", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        val chip: Pair<String, Color>? = when {
            isNextUp -> stringResource(if (stat.isStarted) R.string.worlds_continue else R.string.worlds_start_here) to MaterialTheme.colorScheme.primary
            stat.isMastered -> stringResource(R.string.worlds_mastered) to Color(0xFF16A34A)
            else -> null
        }
        chip?.let { (label, color) ->
            Row(
                Modifier.align(Alignment.TopEnd).padding(end = 14.dp).offset(y = (-10).dp).background(color, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (isNextUp) Icons.AutoMirrored.Filled.ArrowForward else Icons.Filled.CheckCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                Spacer(Modifier.size(4.dp))
                Text(label.uppercase(), color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Arrow between worlds: theme-coloured once the world above is started, dashed grey before (web connector). */
@Composable
private fun Connector(active: Boolean, color: Color) {
    val stroke = if (active) color else Color(0xFFCBD5E1)
    Canvas(Modifier.size(width = 44.dp, height = 40.dp).clearAndSetSemantics {}) {
        val x = size.width / 2
        val w = 3.dp.toPx()
        val dash = if (active) null else PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
        drawLine(stroke, Offset(x, 4.dp.toPx()), Offset(x, size.height - 6.dp.toPx()), w, StrokeCap.Round, dash)
        val tip = Offset(x, size.height - 6.dp.toPx())
        drawLine(stroke, tip, tip + Offset(-8.dp.toPx(), -8.dp.toPx()), w, StrokeCap.Round)
        drawLine(stroke, tip, tip + Offset(8.dp.toPx(), -8.dp.toPx()), w, StrokeCap.Round)
    }
}
