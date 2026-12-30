package com.sparklab.feature.parent

import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sparklab.core.ui.R
import com.sparklab.data.AdultSessionStore
import com.sparklab.data.DataManagementRepository
import com.sparklab.data.GameRepository
import com.sparklab.data.ParentAccountRepository
import com.sparklab.data.ProfileRepository
import com.sparklab.engine.auth.ParentAuth
import com.sparklab.engine.model.MissionProgress
import com.sparklab.engine.model.PlayerProfile
import com.sparklab.engine.model.TelemetryEvent
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** An error that is either a resource (localized) or, if unknown, the auth code's own English message. */
sealed interface AuthError {
    data class Res(@StringRes val id: Int) : AuthError
    data class Plain(val text: String) : AuthError
}

/** The auth code (web parity) speaks English; these are all its messages. */
private fun authError(english: String): AuthError = when (english) {
    "Use at least 8 characters." -> AuthError.Res(R.string.android_password_short)
    "Keep it under 200 characters." -> AuthError.Res(R.string.android_password_long)
    "Please enter a valid email address." -> AuthError.Res(R.string.dashboard_invalid_email)
    "An account with that email already exists." -> AuthError.Res(R.string.android_account_exists)
    else -> AuthError.Plain(english)
}

enum class GateMode { CHECKING, CREATE, SIGN_IN }

/** Activity in the last 7 days, by event kind (web ProfileActivityCard). */
data class ActivityCounts(val started: Int, val completed: Int, val hints: Int, val quizlets: Int, val sandbox: Int) {
    val total get() = started + completed + hints + quizlets + sandbox
}

/** A pending destructive action that needs the parent password again. */
sealed interface PendingDelete {
    data class Profile(val profile: PlayerProfile) : PendingDelete
    data object Everything : PendingDelete
}

data class DashboardUi(
    val gate: GateMode = GateMode.CHECKING,
    val authError: AuthError? = null,
    val pending: Boolean = false,
    val activity: Map<String, ActivityCounts> = emptyMap(),
    val pendingDelete: PendingDelete? = null,
    val confirmError: AuthError? = null,
    val exportDone: Boolean? = null,
)

data class DashboardState(
    val signedInEmail: String?,
    val profiles: List<PlayerProfile>,
    val progress: List<MissionProgress>,
    val ui: DashboardUi,
)

/**
 * Grown-up dashboard. Port of src/app/dashboard/page.tsx: parent account
 * gate (create the first account, then sign in), 30-minute session,
 * profiles with progress, 7-day activity per profile, export, and
 * password-confirmed delete of one profile or everything.
 */
@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val accounts: ParentAccountRepository,
    private val sessions: AdultSessionStore,
    private val profileRepository: ProfileRepository,
    private val gameRepository: GameRepository,
    private val dataManagement: DataManagementRepository,
    @param:ApplicationContext private val context: Context,
) : ViewModel() {

    private val ui = MutableStateFlow(DashboardUi())

    val state: StateFlow<DashboardState> = combine(
        sessions.session, profileRepository.profiles, gameRepository.allProgress(), ui,
    ) { _, profiles, progress, ui ->
        DashboardState(if (sessions.isLive()) sessions.session.value?.email else null, profiles, progress, ui)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardState(null, emptyList(), emptyList(), DashboardUi()))

    init {
        viewModelScope.launch {
            ui.update { it.copy(gate = if (accounts.hasAny()) GateMode.SIGN_IN else GateMode.CREATE) }
            if (sessions.isLive()) loadActivity()
        }
    }

    /** Re-check the session lifetime (called when the screen resumes); expired sessions drop back to the gate. */
    fun refreshSession() {
        if (!sessions.isLive() && sessions.session.value != null) sessions.signOut()
    }

    fun submit(email: String, password: String) {
        val mode = ui.value.gate
        if (mode == GateMode.CHECKING || ui.value.pending) return
        if (!ParentAuth.validateEmail(email)) {
            ui.update { it.copy(authError = AuthError.Res(R.string.dashboard_invalid_email)) }
            return
        }
        ui.update { it.copy(pending = true, authError = null) }
        viewModelScope.launch {
            val error: AuthError? = try {
                if (mode == GateMode.CREATE) {
                    val policy = ParentAuth.validatePassword(password)
                    if (!policy.ok) authError(policy.reasons.first())
                    else { sessions.signIn(accounts.create(email, password)); null }
                } else {
                    if (accounts.verify(email, password)) { sessions.signIn(ParentAuth.normalizeEmail(email)); null }
                    else AuthError.Res(R.string.dashboard_wrong_credentials)
                }
            } catch (e: IllegalArgumentException) {
                authError(e.message ?: "")
            } catch (e: Exception) {
                AuthError.Res(R.string.dashboard_generic_error)
            }
            ui.update { it.copy(pending = false, authError = error, gate = if (error == null) GateMode.SIGN_IN else it.gate) }
            if (error == null) loadActivity()
        }
    }

    fun clearAuthError() = ui.update { it.copy(authError = null) }

    fun signOut() = sessions.signOut()

    private suspend fun loadActivity() {
        val since = System.currentTimeMillis() - SEVEN_DAYS_MS
        val map = profileRepository.profilesSnapshot().associate { p ->
            val events = gameRepository.eventsSince(p.id, since)
            p.id to ActivityCounts(
                started = events.count { it is TelemetryEvent.MissionStart },
                completed = events.count { it is TelemetryEvent.MissionComplete },
                hints = events.count { it is TelemetryEvent.HintUsed },
                quizlets = events.count { it is TelemetryEvent.MasteryCheck },
                sandbox = events.count { it is TelemetryEvent.SandboxSave },
            )
        }
        ui.update { it.copy(activity = map) }
    }

    fun clearActivity(profileId: String) = viewModelScope.launch {
        gameRepository.clearTelemetry(profileId)
        loadActivity()
    }

    fun requestDelete(target: PendingDelete) = ui.update { it.copy(pendingDelete = target, confirmError = null) }

    fun cancelDelete() = ui.update { it.copy(pendingDelete = null, confirmError = null) }

    /** Web confirmAndDelete: re-verify the password, then delete. [onAllDeleted] lets the screen leave. */
    fun confirmDelete(password: String, onAllDeleted: () -> Unit) {
        val target = ui.value.pendingDelete ?: return
        val email = sessions.session.value?.email ?: return
        ui.update { it.copy(pending = true, confirmError = null) }
        viewModelScope.launch {
            if (!accounts.verify(email, password)) {
                ui.update { it.copy(pending = false, confirmError = AuthError.Res(R.string.dashboard_wrong_password)) }
                return@launch
            }
            when (target) {
                is PendingDelete.Profile -> {
                    profileRepository.delete(target.profile.id)
                    ui.update { it.copy(pending = false, pendingDelete = null) }
                    loadActivity()
                }
                PendingDelete.Everything -> {
                    dataManagement.deleteAll()
                    ui.update { DashboardUi(gate = GateMode.CREATE) }
                    onAllDeleted()
                }
            }
        }
    }

    /** Writes the export JSON to a document the parent picked with the system "Save as" dialog. */
    fun export(uri: Uri) = viewModelScope.launch {
        val ok = runCatching {
            val json = dataManagement.exportJson()
            withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) } ?: error("no stream")
            }
        }.isSuccess
        ui.update { it.copy(exportDone = ok) }
    }

    fun dismissExportResult() = ui.update { it.copy(exportDone = null) }

    companion object {
        const val SEVEN_DAYS_MS = 7 * 24 * 60 * 60 * 1000L
        const val RETENTION_DAYS = (TelemetryEvent.RETENTION_MS / (24 * 60 * 60 * 1000L)).toInt()
    }
}
