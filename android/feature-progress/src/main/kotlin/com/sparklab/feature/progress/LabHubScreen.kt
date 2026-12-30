package com.sparklab.feature.progress

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sparklab.core.ui.R
import com.sparklab.core.ui.components.AvatarBadge
import com.sparklab.core.ui.theme.TouchTargets
import com.sparklab.core.ui.theme.parseHexColor
import com.sparklab.engine.content.ContentBundle
import com.sparklab.engine.content.ContentLocalizer
import com.sparklab.engine.model.PlayerProfile

/**
 * The player's home dashboard. Port of components/LabHub.tsx: avatar header,
 * stat strip, current quest, latest discoveries and the lab tools grid
 * (the web's /cms tile is intentionally left out).
 *
 * Android addition: a "Who is playing?" button to switch players.
 */
@Composable
fun LabHubScreen(
    profile: PlayerProfile,
    stats: LabStats,
    quest: Quest?,
    localizer: ContentLocalizer,
    content: ContentBundle?,
    onPlayMission: (String) -> Unit,
    onNavigate: (HomeDestination) -> Unit,
    onSwitchPlayer: () -> Unit,
) {
    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    AvatarBadge(profile.name, profile.avatarColor, profile.avatarAccessory, size = 72.dp)
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.profile_welcome_back, profile.name),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            stringResource(R.string.lab_hub_name_lab, profile.name),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        TextButton(onClick = onSwitchPlayer, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                            Icon(Icons.Filled.SwitchAccount, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(4.dp))
                            Text(stringResource(R.string.profile_title), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat(Icons.Filled.Star, Color(0xFFFACC15), stats.totalStars, stringResource(R.string.lab_hub_stat_stars), Modifier.weight(1f))
                    Stat(Icons.Filled.AutoAwesome, MaterialTheme.colorScheme.primary, stats.completedMissions, stringResource(R.string.lab_hub_stat_missions), Modifier.weight(1f))
                    Stat(Icons.Filled.AutoStories, Color(0xFF0284C7), stats.discoveries.size, stringResource(R.string.lab_hub_stat_discoveries), Modifier.weight(1f))
                    Stat(Icons.Filled.EmojiEvents, Color(0xFFD97706), stats.badgeCount, stringResource(R.string.lab_hub_stat_badges), Modifier.weight(1f))
                }

                when {
                    quest != null -> QuestCard(quest, localizer) { onPlayMission(quest.mission.missionId) }
                    stats.completedMissions > 0 -> Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFFF0FDF4),
                        border = BorderStroke(2.dp, Color(0xFFBBF7D0)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(R.string.lab_hub_master_scientist).uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color(0xFF166534))
                            Text(stringResource(R.string.lab_hub_master_scientist_msg), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }

                val recent = stats.discoveries.take(3)
                if (recent.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SectionTitle(stringResource(R.string.lab_hub_latest_discoveries), Modifier.weight(1f))
                            TextButton(onClick = { onNavigate(HomeDestination.NOTEBOOK) }) { Text(stringResource(R.string.lab_hub_see_all)) }
                        }
                        for (d in recent) {
                            Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Icon(Icons.Filled.AutoStories, contentDescription = null, tint = Color(0xFF0284C7))
                                    Column {
                                        val text = discoveryText(d, content)
                                        Text(text.label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(text.explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }

                SectionTitle(stringResource(R.string.lab_hub_lab_tools))
                val tools = listOf(
                    Triple(Icons.Filled.PlayArrow, stringResource(R.string.menu_play), HomeDestination.WORLDS),
                    Triple(Icons.Filled.Science, stringResource(R.string.lab_hub_sandbox), HomeDestination.SANDBOX),
                    Triple(Icons.Filled.AutoStories, stringResource(R.string.lab_hub_notebook), HomeDestination.NOTEBOOK),
                    Triple(Icons.Filled.EmojiEvents, stringResource(R.string.lab_hub_badges), HomeDestination.BADGES),
                    Triple(Icons.Filled.GridOn, stringResource(R.string.periodic_table_title), HomeDestination.PERIODIC_TABLE),
                    Triple(Icons.Filled.Settings, stringResource(R.string.menu_settings), HomeDestination.SETTINGS),
                    Triple(Icons.Filled.FamilyRestroom, stringResource(R.string.menu_dashboard), HomeDestination.DASHBOARD),
                )
                for (row in tools.chunked(2)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for ((icon, label, dest) in row) {
                            ToolCard(icon, label, primary = dest == HomeDestination.WORLDS, modifier = Modifier.weight(1f)) { onNavigate(dest) }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

@Composable
private fun Stat(icon: ImageVector, tint: Color, value: Int, label: String, modifier: Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = "$value $label" },
    ) {
        Column(Modifier.padding(vertical = 10.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text("$value", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            }
            Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun QuestCard(quest: Quest, localizer: ContentLocalizer, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.lab_hub_current_quest).uppercase(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(localizer.missionTitle(quest.mission), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(localizer.missionBrief(quest.mission), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        localizer.worldName(quest.world),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = parseHexColor(quest.world.themeColor) ?: MaterialTheme.colorScheme.primary,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.lab_hub_play_short), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun ToolCard(icon: ImageVector, label: String, primary: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        contentColor = if (primary) Color.White else MaterialTheme.colorScheme.onSurface,
        border = if (primary) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.heightIn(min = 72.dp),
    ) {
        Column(Modifier.padding(12.dp).heightIn(min = TouchTargets.Min), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(icon, contentDescription = null)
            Spacer(Modifier.size(4.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 2)
        }
    }
}
