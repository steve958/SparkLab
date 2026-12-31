package com.sparklab.feature.progress

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sparklab.core.ui.R
import com.sparklab.core.ui.components.Avatar
import com.sparklab.core.ui.components.AvatarBadge
import com.sparklab.core.ui.theme.TouchTargets
import com.sparklab.core.ui.theme.parseHexColor
import com.sparklab.engine.model.AgeBand
import com.sparklab.engine.model.PlayerProfile

/** The two bands the web offers at profile creation. */
private val AGE_BANDS = listOf(AgeBand.AGES_8_10 to "8-10", AgeBand.AGES_11_14 to "11-14", AgeBand.AGES_15_16 to "15+")

internal fun AgeBand.label() = when (this) {
    AgeBand.AGES_6_7 -> "6-7"
    AgeBand.AGES_8_10 -> "8-10"
    AgeBand.AGES_11_14 -> "11-14"
    AgeBand.AGES_15_16 -> "15+"
}

/** Max name length, same as the web input's maxLength. */
private const val MAX_NAME = 20

/**
 * "Who is playing?" Port of the web's components/ProfileSelector.tsx. Names
 * are pseudonymous and stay on the device.
 *
 * Android addition: deleting asks for confirmation (the web deletes on a
 * single tap), using the dashboard's existing "Delete …'s profile?" string.
 */
@Composable
fun ProfileSelectorScreen(
    profiles: List<PlayerProfile>,
    onSelect: (String) -> Unit,
    onCreate: (name: String, ageBand: AgeBand, color: String, accessory: String) -> Unit,
    onDelete: (String) -> Unit,
) {
    // A first-time player goes straight to the create form.
    var creating by rememberSaveable { mutableStateOf(profiles.isEmpty()) }
    var pendingDelete by remember { mutableStateOf<PlayerProfile?>(null) }

    Scaffold { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 480.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.profile_title),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                )

                for (profile in profiles) {
                    ProfileRow(profile, onSelect = { onSelect(profile.id) }, onDelete = { pendingDelete = profile })
                }

                Spacer(Modifier.size(4.dp))
                if (creating) {
                    CreateProfileForm(
                        canCancel = profiles.isNotEmpty(),
                        onCancel = { creating = false },
                        onCreate = { name, band, color, accessory ->
                            onCreate(name, band, color, accessory)
                            creating = false
                        },
                    )
                } else {
                    OutlinedButton(
                        onClick = { creating = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = TouchTargets.Primary),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Icon(Icons.Filled.PersonAdd, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(R.string.profile_new), fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }

    pendingDelete?.let { profile ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.dashboard_delete_profile_title, profile.name)) },
            confirmButton = {
                TextButton(onClick = { onDelete(profile.id); pendingDelete = null }) {
                    Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }
}

@Composable
private fun ProfileRow(profile: PlayerProfile, onSelect: () -> Unit, onDelete: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.outlineVariant),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).clickable(onClick = onSelect).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                AvatarBadge(profile.name, profile.avatarColor, profile.avatarAccessory, size = 44.dp)
                Column {
                    Text(profile.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${stringResource(R.string.profile_age)} ${profile.ageBand.label()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val deleteLabel = "${stringResource(R.string.profile_delete)} — ${profile.name}"
            IconButton(onClick = onDelete, modifier = Modifier.padding(end = 4.dp)) {
                Icon(Icons.Filled.Delete, contentDescription = deleteLabel, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun CreateProfileForm(
    canCancel: Boolean,
    onCancel: () -> Unit,
    onCreate: (String, AgeBand, String, String) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var ageBand by rememberSaveable { mutableStateOf(AgeBand.AGES_8_10) }
    var color by rememberSaveable { mutableStateOf(Avatar.DEFAULT_COLOR) }
    var accessory by rememberSaveable { mutableStateOf(Avatar.DEFAULT_ACCESSORY) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(MAX_NAME) },
                label = { Text(stringResource(R.string.profile_name_placeholder)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )

            Text(stringResource(R.string.profile_age), style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((band, label) in AGE_BANDS) {
                    FilterChip(
                        selected = ageBand == band,
                        onClick = { ageBand = band },
                        label = { Text(label, fontWeight = FontWeight.Medium) },
                        modifier = Modifier.heightIn(min = TouchTargets.Min),
                    )
                }
            }

            AvatarBuilder(
                name = name.ifBlank { "?" },
                color = color,
                accessory = accessory,
                onColor = { color = it },
                onAccessory = { accessory = it },
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canCancel) {
                    OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f).heightIn(min = TouchTargets.Min)) {
                        Text(stringResource(R.string.profile_cancel))
                    }
                }
                Button(
                    onClick = { onCreate(name, ageBand, color, accessory) },
                    enabled = name.isNotBlank(),
                    modifier = Modifier.weight(1f).heightIn(min = TouchTargets.Min),
                ) { Text(stringResource(R.string.profile_create)) }
            }
        }
    }
}

/** Colour swatches + accessory icons with a live preview. Port of components/AvatarBuilder.tsx. */
@Composable
fun AvatarBuilder(
    name: String,
    color: String,
    accessory: String,
    onColor: (String) -> Unit,
    onAccessory: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            AvatarBadge(name, color, accessory, size = 80.dp)
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.avatar_builder_your_lab_badge), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Text(stringResource(R.string.avatar_builder_color), style = MaterialTheme.typography.labelLarge)
        val colorGroup = stringResource(R.string.avatar_builder_color_aria)
        FlowRow(
            Modifier.selectableGroup().semantics { contentDescription = colorGroup },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (swatch in Avatar.PALETTE) {
                val selected = swatch == color
                val label = stringResource(R.string.avatar_builder_color_swatch_aria, swatch)
                Box(
                    Modifier
                        .size(TouchTargets.Min)
                        .selectable(selected = selected, role = Role.RadioButton, onClick = { onColor(swatch) })
                        .semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(if (selected) 40.dp else 36.dp)
                            .background(parseHexColor(swatch) ?: Color.Gray, CircleShape)
                            .border(3.dp, if (selected) Color(0xFF0F172A) else Color.White, CircleShape),
                    )
                }
            }
        }

        Text(stringResource(R.string.avatar_builder_accessory), style = MaterialTheme.typography.labelLarge)
        val accessoryGroup = stringResource(R.string.avatar_builder_accessory_aria)
        FlowRow(
            Modifier.selectableGroup().semantics { contentDescription = accessoryGroup },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for ((key, icon) in Avatar.ACCESSORIES) {
                val selected = key == accessory
                val label = stringResource(R.string.avatar_builder_accessory_aria_item, key)
                Box(
                    Modifier
                        .size(TouchTargets.Min)
                        .border(2.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                        .background(if (selected) MaterialTheme.colorScheme.surface else Color.Transparent, RoundedCornerShape(12.dp))
                        .selectable(selected = selected, role = Role.RadioButton, onClick = { onAccessory(key) })
                        .semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
