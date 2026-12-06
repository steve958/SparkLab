package com.sparklab.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.sparklab.engine.model.AgeBand
import com.sparklab.engine.model.DiscoveryKind
import com.sparklab.engine.model.MasteryPhase

// Room tables mirroring the web's Dexie stores (src/lib/db.ts, schema v5).
// Table names and keys match the Dexie store names, so the data export stays
// shape-compatible with the web's exportAllData().

@Entity(tableName = "profiles", indices = [Index("createdAt")])
data class ProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val avatar: String,
    val createdAt: Long,
    val ageBand: AgeBand,
    val onboardingCompleted: Boolean?,
    val avatarColor: String?,
    val avatarAccessory: String?,
)

@Entity(tableName = "progress", primaryKeys = ["profileId", "missionId"], indices = [Index("profileId")])
data class MissionProgressEntity(
    val profileId: String,
    val missionId: String,
    val stars: Int,
    val completedAt: Long?,
    val attempts: Int,
    val bestIndependenceScore: Double,
)

/** Autosaved mission scene. [historyJson] is a serialized SceneHistory. */
@Entity(tableName = "saves", primaryKeys = ["profileId", "missionId"], indices = [Index("profileId")])
data class SaveSlotEntity(
    val profileId: String,
    val missionId: String,
    val historyJson: String,
    val timestamp: Long,
)

@Entity(tableName = "settings")
data class SettingsEntity(
    @PrimaryKey val profileId: String,
    val reducedMotion: Boolean,
    val soundEnabled: Boolean,
    val highContrast: Boolean,
    val language: String,
)

@Entity(tableName = "discoveries", indices = [Index("profileId"), Index("createdAt")])
data class DiscoveryEntity(
    @PrimaryKey val id: String,
    val profileId: String,
    val kind: DiscoveryKind,
    val refId: String,
    val label: String,
    val explanation: String,
    val createdAt: Long,
)

@Entity(tableName = "badges", primaryKeys = ["profileId", "badgeId"], indices = [Index("profileId")])
data class BadgeAwardEntity(
    val profileId: String,
    val badgeId: String,
    val earnedAt: Long,
)

@Entity(
    tableName = "mastery_results",
    primaryKeys = ["profileId", "worldId", "phase"],
    indices = [Index("profileId")],
)
data class MasteryResultEntity(
    val profileId: String,
    val worldId: String,
    val phase: MasteryPhase,
    val correctCount: Int,
    val totalCount: Int,
    val takenAt: Long,
)

@Entity(tableName = "parents")
data class ParentAccountEntity(
    @PrimaryKey val email: String,
    val passwordHash: String,
    val salt: String,
    val iterations: Int,
    val createdAt: Long,
    val lastLoginAt: Long?,
)

/** [payloadJson] is the full serialized TelemetryEvent; [kind] is its serial name. */
@Entity(tableName = "telemetry", indices = [Index("profileId"), Index("ts")])
data class TelemetryEventEntity(
    @PrimaryKey val id: String,
    val profileId: String,
    val kind: String,
    val ts: Long,
    val payloadJson: String,
)
