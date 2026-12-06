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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sparklab.core.ui.R
import com.sparklab.core.ui.components.ContentIcons
import com.sparklab.core.ui.components.LoadingBox
import com.sparklab.core.ui.components.MoleculePreview
import com.sparklab.core.ui.components.SparkScreen
import com.sparklab.core.ui.theme.parseHexColor
import com.sparklab.engine.model.BadgeDefinition
import com.sparklab.engine.model.Discovery
import com.sparklab.engine.model.DiscoveryKind
import java.text.DateFormat
import java.util.Date

/**
 * The player's notebook: one sticker per discovery, newest first, with a
 * structure picture when the entry is a molecule. Port of src/app/notebook/page.tsx.
 */
@Composable
fun NotebookScreen(onBack: () -> Unit, onPickMission: () -> Unit, viewModel: CollectionsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val profile = state.profile
    val title = if (profile != null) stringResource(R.string.notebook_page_title_owner, profile.name) else stringResource(R.string.lab_hub_notebook)
    SparkScreen(title = title, onBack = onBack) { padding ->
        val content = state.content
        if (state.loading || content == null) {
            LoadingBox(Modifier.padding(padding))
            return@SparkScreen
        }
        val locale = LocalConfiguration.current.locales[0]
        val dateFormat = remember(locale) { DateFormat.getDateInstance(DateFormat.MEDIUM, locale) }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(stringResource(R.string.notebook_page_subtitle), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (state.discoveries.isEmpty()) {
                item { EmptyNotebook(onPickMission) }
            }
            items(state.discoveries, key = { it.id }) { d ->
                DiscoveryCard(d, CollectionsViewModel.moleculeFor(d, content), content::elementBySymbol, dateFormat.format(Date(d.createdAt)))
            }
        }
    }
}

@Composable
private fun EmptyNotebook(onPickMission: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(40.dp))
            Text(stringResource(R.string.notebook_page_empty_title), fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.notebook_page_empty_body), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.size(6.dp))
            Button(onClick = onPickMission) { Text(stringResource(R.string.notebook_page_pick_mission)) }
        }
    }
}

@Composable
private fun DiscoveryCard(
    d: Discovery,
    molecule: com.sparklab.engine.model.Molecule?,
    elementFor: (String) -> com.sparklab.engine.model.Element?,
    date: String,
) {
    val kind = stringResource(
        when (d.kind) {
            DiscoveryKind.MISSION_COMPLETE -> R.string.notebook_page_kind_mission
            DiscoveryKind.SANDBOX_MOLECULE -> R.string.notebook_page_kind_sandbox
            DiscoveryKind.FIRST_ELEMENT_BUILT -> R.string.notebook_page_kind_element
        },
    )
    Surface(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (molecule != null) {
                Box(
                    Modifier.size(64.dp).background(Color(0xFFF0F9FF), RoundedCornerShape(12.dp)).border(1.dp, Color(0xFFE0F2FE), RoundedCornerShape(12.dp)).padding(4.dp),
                ) { MoleculePreview(molecule, elementFor, Modifier.fillMaxSize()) }
            } else {
                Box(Modifier.size(40.dp).background(Color(0xFFE0F2FE), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Icon(
                        if (d.kind == DiscoveryKind.MISSION_COMPLETE) Icons.Filled.AutoAwesome else Icons.Filled.AutoStories,
                        contentDescription = null,
                        tint = Color(0xFF0369A1),
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                // Label and explanation are stored text captured at discovery time (as on the web).
                Text(d.label, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Text(d.explanation, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.size(6.dp))
                Text(
                    listOfNotNull(kind, molecule?.formulaHill, date).joinToString(" · ").uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
}

/**
 * Every badge, earned ones in colour and locked ones in grey with a lock.
 * Port of src/app/badges/page.tsx. Titles and descriptions come from
 * badges.json (English, as on the web).
 */
@Composable
fun BadgesScreen(onBack: () -> Unit, viewModel: CollectionsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SparkScreen(title = stringResource(R.string.badges_page_title), onBack = onBack) { padding ->
        val content = state.content
        if (state.loading || content == null) {
            LoadingBox(Modifier.padding(padding))
            return@SparkScreen
        }
        val earnedCount = content.badges.count { it.badgeId in state.earnedBadgeIds }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    stringResource(R.string.badges_page_summary, earnedCount.toString(), content.badges.size.toString()),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(content.badges, key = { it.badgeId }) { def -> BadgeCard(def, def.badgeId in state.earnedBadgeIds) }
        }
    }
}

@Composable
private fun BadgeCard(def: BadgeDefinition, earned: Boolean) {
    val color = if (earned) parseHexColor(def.color ?: "#15803d") ?: Color(0xFF15803D) else Color(0xFFCBD5E1)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (earned) MaterialTheme.colorScheme.surface else Color(0xFFF8FAFC),
        border = BorderStroke(2.dp, if (earned) MaterialTheme.colorScheme.outlineVariant else Color(0xFFF1F5F9)),
        shadowElevation = if (earned) 1.dp else 0.dp,
        modifier = Modifier.semantics(mergeDescendants = true) {},
    ) {
        Box {
            if (!earned) {
                // Locked is shown by the grey badge + lock icon; text stays full-contrast (as on the web).
                val locked = stringResource(R.string.missions_locked)
                Icon(
                    Icons.Filled.Lock,
                    contentDescription = locked,
                    tint = Color(0xFF64748B),
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(14.dp).semantics { contentDescription = locked },
                )
            }
            Column(Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(56.dp).background(color, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(ContentIcons.lucide(def.icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                }
                Text(def.title, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text(def.description, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = Color(0xFF334155))
            }
        }
    }
}
