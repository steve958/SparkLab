package com.sparklab.feature.parent

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sparklab.core.ui.R
import com.sparklab.core.ui.components.AvatarBadge
import com.sparklab.core.ui.components.SparkScreen
import com.sparklab.core.ui.theme.TouchTargets
import com.sparklab.engine.model.MissionProgress
import com.sparklab.engine.model.PlayerProfile

@Composable
private fun AuthError.text(): String = when (this) {
    is AuthError.Res -> stringResource(id)
    is AuthError.Plain -> text
}

/** Grown-up dashboard behind the parent gate. Port of src/app/dashboard/page.tsx. */
@Composable
fun DashboardScreen(
    onBack: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onAllDeleted: () -> Unit,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        viewModel.refreshSession()
        onPauseOrDispose {}
    }
    val email = state.signedInEmail
    if (email == null) {
        ParentGate(state.ui, viewModel::submit, viewModel::clearAuthError, onBack, onOpenPrivacy)
    } else {
        SignedIn(email, state, viewModel, onBack, onAllDeleted)
    }
}

@Composable
private fun ParentGate(
    ui: DashboardUi,
    onSubmit: (String, String) -> Unit,
    onEdit: () -> Unit,
    onBack: () -> Unit,
    onOpenPrivacy: () -> Unit,
) {
    var email by rememberSaveable { mutableStateOf("") }
    val passwordState = rememberTextFieldState()
    val password = passwordState.text.toString()
    LaunchedEffect(password) { if (password.isNotEmpty()) onEdit() }
    val create = ui.gate == GateMode.CREATE
    SparkScreen(title = stringResource(R.string.dashboard_title), onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 380.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(64.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Shield, contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
                }
                Text(
                    stringResource(
                        when (ui.gate) {
                            GateMode.CREATE -> R.string.dashboard_create_account_intro
                            GateMode.SIGN_IN -> R.string.dashboard_signin_intro
                            GateMode.CHECKING -> R.string.dashboard_loading_intro
                        },
                    ),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (ui.gate != GateMode.CHECKING) {
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it; onEdit() },
                        label = { Text(stringResource(R.string.dashboard_email_label)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    // Secure field: masked, and copy/cut are disabled.
                    OutlinedSecureTextField(
                        state = passwordState,
                        label = { Text(stringResource(R.string.dashboard_password_label)) },
                        supportingText = if (create) ({ Text(stringResource(R.string.dashboard_password_hint)) }) else null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    ui.authError?.let {
                        Text(it.text(), color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive })
                    }
                    Button(
                        onClick = { onSubmit(email, password) },
                        enabled = !ui.pending && email.isNotBlank() && password.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().heightIn(min = TouchTargets.Primary),
                    ) {
                        if (ui.pending) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
                        else Text(stringResource(if (create) R.string.dashboard_create_account_btn else R.string.dashboard_signin_btn))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.dashboard_all_local), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = onOpenPrivacy) { Text(stringResource(R.string.dashboard_privacy_link), style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SignedIn(email: String, state: DashboardState, viewModel: DashboardViewModel, onBack: () -> Unit, onAllDeleted: () -> Unit) {
    val ui = state.ui
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) viewModel.export(uri)
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.dashboard_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.menu_back))
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::signOut) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = stringResource(R.string.menu_sign_out))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.dashboard_signed_in_as, email), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                SectionHeader(Icons.Filled.Group, stringResource(R.string.dashboard_profiles))
                if (state.profiles.isEmpty()) Text(stringResource(R.string.dashboard_no_profiles), color = MaterialTheme.colorScheme.onSurfaceVariant)
                for (p in state.profiles) ProfileRow(p, state.progress) { viewModel.requestDelete(PendingDelete.Profile(p)) }

                SectionHeader(Icons.Filled.Insights, stringResource(R.string.dashboard_recent_activity))
                if (state.profiles.isEmpty()) Text(stringResource(R.string.dashboard_no_profiles), color = MaterialTheme.colorScheme.onSurfaceVariant)
                for (p in state.profiles) ActivityCard(p.name, ui.activity[p.id]) { viewModel.clearActivity(p.id) }
                Text(stringResource(R.string.dashboard_telemetry_retention, DashboardViewModel.RETENTION_DAYS.toString()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                SectionHeader(Icons.Filled.AutoStories, stringResource(R.string.dashboard_data_management))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { exporter.launch("sparklab-data-${System.currentTimeMillis()}.json") }, modifier = Modifier.heightIn(min = TouchTargets.Min)) {
                        Icon(Icons.Filled.Download, contentDescription = null)
                        Spacer(Modifier.size(6.dp))
                        Text(stringResource(R.string.dashboard_export))
                    }
                    Button(
                        onClick = { viewModel.requestDelete(PendingDelete.Everything) },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.heightIn(min = TouchTargets.Min),
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = null)
                        Spacer(Modifier.size(6.dp))
                        Text(stringResource(R.string.dashboard_delete))
                    }
                }
                Text(stringResource(R.string.dashboard_data_management_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    ui.pendingDelete?.let { target ->
        ConfirmDeleteDialog(target, ui, onConfirm = { pw -> viewModel.confirmDelete(pw, onAllDeleted) }, onCancel = viewModel::cancelDelete)
    }
    ui.exportDone?.let { ok ->
        AlertDialog(
            onDismissRequest = viewModel::dismissExportResult,
            text = { Text(stringResource(if (ok) R.string.android_export_done else R.string.dashboard_generic_error)) },
            confirmButton = { TextButton(onClick = viewModel::dismissExportResult) { Text(stringResource(R.string.common_close)) } },
        )
    }
}

@Composable
private fun SectionHeader(icon: ImageVector, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.size(8.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ProfileRow(profile: PlayerProfile, progress: List<MissionProgress>, onDelete: () -> Unit) {
    val mine = progress.filter { it.profileId == profile.id }
    // Same counting as the web dashboard: missions with a completion timestamp, and total stars.
    val completed = mine.count { it.completedAt != null }
    val stars = mine.sumOf { it.stars }
    Surface(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AvatarBadge(profile.name, profile.avatarColor, profile.avatarAccessory, size = 40.dp)
            Column(Modifier.weight(1f)) {
                Text(profile.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.dashboard_age_label, profile.ageBand.label()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(stringResource(R.string.dashboard_missions_short, completed.toString()), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.dashboard_stars_short, stars.toString()), style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.dashboard_delete_profile_aria, profile.name), tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun ActivityCard(name: String, counts: ActivityCounts?, onClear: () -> Unit) {
    Surface(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                TextButton(onClick = onClear, enabled = (counts?.total ?: 0) > 0) { Text(stringResource(R.string.dashboard_clear_activity)) }
            }
            when {
                counts == null -> Text(stringResource(R.string.common_loading_short), style = MaterialTheme.typography.bodySmall)
                counts.total == 0 -> Text(stringResource(R.string.dashboard_no_recent_activity), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // Wraps into rows on narrow screens so labels like "Completed" aren't cut off.
                else -> FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val cell = Modifier.widthIn(min = 96.dp)
                    Stat(stringResource(R.string.dashboard_activity_started), counts.started, cell)
                    Stat(stringResource(R.string.dashboard_activity_completed), counts.completed, cell)
                    Stat(stringResource(R.string.dashboard_activity_hints), counts.hints, cell)
                    Stat(stringResource(R.string.dashboard_activity_quizlets), counts.quizlets, cell)
                    Stat(stringResource(R.string.dashboard_activity_sandbox), counts.sandbox, cell)
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: Int, modifier: Modifier) {
    Column(
        modifier.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f), RoundedCornerShape(8.dp)).padding(vertical = 6.dp, horizontal = 2.dp)
            .semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 6.dp))
        Text("$value", fontWeight = FontWeight.Bold)
    }
}

/** Password re-entry before deleting one profile or everything (web confirmAndDelete dialogs). */
@Composable
private fun ConfirmDeleteDialog(target: PendingDelete, ui: DashboardUi, onConfirm: (String) -> Unit, onCancel: () -> Unit) {
    val passwordState = remember(target) { TextFieldState() }
    val password = passwordState.text.toString()
    val (title, text, confirm, cancel) = when (target) {
        is PendingDelete.Profile -> listOf(
            stringResource(R.string.dashboard_delete_profile_title, target.profile.name),
            stringResource(R.string.dashboard_delete_profile_text),
            stringResource(R.string.dashboard_delete_profile_btn),
            stringResource(R.string.common_cancel),
        )
        PendingDelete.Everything -> listOf(
            stringResource(R.string.dashboard_delete_confirm_title),
            stringResource(R.string.dashboard_delete_confirm_text),
            stringResource(R.string.dashboard_delete_confirm),
            stringResource(R.string.dashboard_delete_cancel),
        )
    }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(text)
                OutlinedSecureTextField(
                    state = passwordState,
                    label = { Text(stringResource(R.string.dashboard_reenter_password)) },
                )
                ui.confirmError?.let { Text(it.text(), color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }) }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(password) },
                enabled = password.isNotEmpty() && !ui.pending,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(cancel) } },
    )
}

private fun com.sparklab.engine.model.AgeBand.label() = when (this) {
    com.sparklab.engine.model.AgeBand.AGES_6_7 -> "6-7"
    com.sparklab.engine.model.AgeBand.AGES_8_10 -> "8-10"
    com.sparklab.engine.model.AgeBand.AGES_11_14 -> "11-14"
    com.sparklab.engine.model.AgeBand.AGES_15_16 -> "15-16"
}
