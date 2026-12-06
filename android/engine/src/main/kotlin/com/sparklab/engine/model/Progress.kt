package com.sparklab.engine.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator

// ============================================================================
// Player progress, identity and trust-surface models. Port of the
// "Player Progress" section of src/types/index.ts. These are domain models;
// the Room entities in :data map to and from them.
// ============================================================================

@Serializable
data class PlayerProfile(
    val id: String,
    val name: String,
    val avatar: String,
    val createdAt: Long,
    val ageBand: AgeBand,
    /** Null on legacy profiles is treated as "completed" (no re-onboarding). */
    val onboardingCompleted: Boolean? = null,
    val avatarColor: String? = null,
    val avatarAccessory: String? = null,
)

@Serializable
data class MissionProgress(
    val profileId: String,
    val missionId: String,
    val stars: Int,
    val completedAt: Long?,
    val attempts: Int,
    val bestIndependenceScore: Double,
)

@Serializable
enum class DiscoveryKind {
    @SerialName("mission-complete") MISSION_COMPLETE,
    @SerialName("sandbox-molecule") SANDBOX_MOLECULE,
    @SerialName("first-element-built") FIRST_ELEMENT_BUILT,
}

@Serializable
data class Discovery(
    val id: String,
    val profileId: String,
    val kind: DiscoveryKind,
    /** missionId, matched moleculeId, or "free-form". */
    val refId: String,
    val label: String,
    val explanation: String,
    val createdAt: Long,
)

@Serializable
data class BadgeAward(
    val profileId: String,
    val badgeId: String,
    val earnedAt: Long,
)

@Serializable
enum class MasteryPhase { @SerialName("pre") PRE, @SerialName("post") POST }

@Serializable
data class MasteryCheckResult(
    val profileId: String,
    val worldId: String,
    val phase: MasteryPhase,
    val correctCount: Int,
    val totalCount: Int,
    val takenAt: Long,
)

@Serializable
data class PlayerSettings(
    val profileId: String,
    val reducedMotion: Boolean = false,
    val soundEnabled: Boolean = true,
    val highContrast: Boolean = false,
    val language: String = "en",
)

/**
 * Local parent account. PBKDF2 parameters and base64 encoding must stay
 * identical to the web's src/lib/parent-auth.ts so exports are portable.
 */
@Serializable
data class ParentAccount(
    val email: String,
    val passwordHash: String,
    val salt: String,
    val iterations: Int,
    val createdAt: Long,
    val lastLoginAt: Long?,
)

@Serializable
enum class AdultSessionType { @SerialName("parent") PARENT, @SerialName("teacher") TEACHER }

@Serializable
data class AdultSession(
    val type: AdultSessionType,
    val email: String? = null,
    val createdAt: Long,
    val expiresAt: Long,
)

/**
 * Privacy-reviewed telemetry. No free-text fields. Stored on device only,
 * 90-day rolling retention (see app/compliance/posture.md).
 */
@Serializable
@JsonClassDiscriminator("kind")
sealed interface TelemetryEvent {
    val id: String
    val profileId: String
    val ts: Long

    @Serializable @SerialName("mission_start")
    data class MissionStart(
        override val id: String,
        override val profileId: String,
        override val ts: Long,
        val missionId: String,
        val worldId: String,
        val ageBand: AgeBand,
    ) : TelemetryEvent

    @Serializable @SerialName("mission_complete")
    data class MissionComplete(
        override val id: String,
        override val profileId: String,
        override val ts: Long,
        val missionId: String,
        val worldId: String,
        val ageBand: AgeBand,
        val stars: Int,
        val hintsUsed: Int,
        val attempts: Int,
        val durationMs: Long,
    ) : TelemetryEvent

    /** Left a started mission without completing it (churn points). */
    @Serializable @SerialName("mission_abandon")
    data class MissionAbandon(
        override val id: String,
        override val profileId: String,
        override val ts: Long,
        val missionId: String,
        val worldId: String,
        val ageBand: AgeBand,
        /** Failed Checks so far. */
        val attempts: Int,
        /** Outcome of the last failed Check (an AttemptOutcome serial name), never free text. */
        val lastError: String?,
        val durationMs: Long,
    ) : TelemetryEvent

    @Serializable @SerialName("hint_used")
    data class HintUsed(
        override val id: String,
        override val profileId: String,
        override val ts: Long,
        val missionId: String,
        val tier: Int,
        /** An [AttemptOutcome] serial name, or "no-attempt-yet". */
        val outcome: String,
    ) : TelemetryEvent

    @Serializable @SerialName("mastery_check")
    data class MasteryCheck(
        override val id: String,
        override val profileId: String,
        override val ts: Long,
        val worldId: String,
        val phase: MasteryPhase,
        val correctCount: Int,
        val totalCount: Int,
    ) : TelemetryEvent

    @Serializable @SerialName("sandbox_save")
    data class SandboxSave(
        override val id: String,
        override val profileId: String,
        override val ts: Long,
        /** Null when the structure didn't match a known molecule. */
        val moleculeId: String?,
        val atomCount: Int,
    ) : TelemetryEvent

    companion object {
        const val RETENTION_MS: Long = 90L * 24 * 60 * 60 * 1000
    }
}
