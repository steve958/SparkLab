package com.sparklab.feature.parent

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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Monitor
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sparklab.core.ui.R
import com.sparklab.core.ui.components.LoadingBox
import com.sparklab.core.ui.components.SparkScreen
import com.sparklab.core.ui.theme.TouchTargets

/**
 * Settings. Port of the web's src/app/settings/page.tsx.
 *  - Sound: stored per profile; Android has no sound effects yet, so it has no audible effect today.
 *  - Reduced motion: turns off the canvas shake and hint pulse.
 *  - High contrast: switches to the high-contrast colour scheme (the web's toggle is stored but has no visual effect).
 *  - Language: app-wide per-app locale.
 */
@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenPrivacy: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SparkScreen(title = stringResource(R.string.settings_title), onBack = onBack) { padding ->
        if (state == SettingsUiState.Loading) {
            LoadingBox(Modifier.padding(padding))
            return@SparkScreen
        }
        val settings = (state as? SettingsUiState.Ready)?.settings
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 480.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.settings_subtitle), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (settings == null) {
                    Text(stringResource(R.string.settings_no_profile), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val sound = settings?.soundEnabled != false
                ToggleRow(
                    icon = if (sound) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                    title = stringResource(R.string.settings_sound),
                    description = stringResource(R.string.settings_sound_desc),
                    checked = sound,
                    enabled = settings != null,
                    onChange = viewModel::setSound,
                )
                ToggleRow(
                    icon = Icons.Filled.Monitor,
                    title = stringResource(R.string.settings_reduced_motion),
                    description = stringResource(R.string.settings_reduced_motion_desc),
                    checked = settings?.reducedMotion == true,
                    enabled = settings != null,
                    onChange = viewModel::setReducedMotion,
                )
                ToggleRow(
                    icon = Icons.Filled.Contrast,
                    title = stringResource(R.string.settings_high_contrast),
                    description = stringResource(R.string.settings_high_contrast_desc),
                    checked = settings?.highContrast == true,
                    enabled = settings != null,
                    onChange = viewModel::setHighContrast,
                )
                LanguageCard(viewModel::setLanguage)
                SettingsCard(onClick = onOpenPrivacy) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.size(12.dp))
                        Column {
                            Text(stringResource(R.string.settings_privacy_title), fontWeight = FontWeight.Medium)
                            Text(stringResource(R.string.settings_privacy_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    if (onClick != null) Surface(onClick = onClick, shape = shape, border = border, modifier = Modifier.fillMaxWidth()) { content() }
    else Surface(shape = shape, border = border, modifier = Modifier.fillMaxWidth()) { content() }
}

/** The whole row toggles (large touch target), announced as a switch. */
@Composable
private fun ToggleRow(icon: ImageVector, title: String, description: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    SettingsCard {
        Row(
            Modifier
                .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
                .padding(16.dp)
                .heightIn(min = TouchTargets.Min),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Medium)
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // The Row handles the click; the Switch is visual only.
            Switch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
    }
}

@Composable
private fun LanguageCard(onSelect: (String) -> Unit) {
    val shipped = stringArrayResource(R.array.shipped_locales).toSet()
    val languages = APP_LANGUAGES.filter { it.first in shipped }
    val selected = SettingsViewModel.selectedLanguage(LocalConfiguration.current.locales[0], languages)
    SettingsCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.size(12.dp))
                Text(stringResource(R.string.settings_language), fontWeight = FontWeight.Medium)
            }
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (row in languages.chunked(2)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((tag, label) in row) {
                            val isSelected = tag == selected
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(2.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = TouchTargets.Min)
                                    .selectable(selected = isSelected, role = Role.RadioButton, onClick = { if (!isSelected) onSelect(tag) }),
                            ) {
                                Text(
                                    label,
                                    modifier = Modifier.padding(12.dp),
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
