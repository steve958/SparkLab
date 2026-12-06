package com.sparklab.data.db

import com.sparklab.engine.model.BadgeAward
import com.sparklab.engine.model.Discovery
import com.sparklab.engine.model.MasteryCheckResult
import com.sparklab.engine.model.MissionProgress
import com.sparklab.engine.model.PlayerProfile
import com.sparklab.engine.model.PlayerSettings
import com.sparklab.engine.model.TelemetryEvent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// Entity <-> domain mappers. Domain models live in :engine (no Room there).

fun ProfileEntity.toDomain() = PlayerProfile(id, name, avatar, createdAt, ageBand, onboardingCompleted, avatarColor, avatarAccessory)
fun PlayerProfile.toEntity() = ProfileEntity(id, name, avatar, createdAt, ageBand, onboardingCompleted, avatarColor, avatarAccessory)

fun MissionProgressEntity.toDomain() = MissionProgress(profileId, missionId, stars, completedAt, attempts, bestIndependenceScore)
fun MissionProgress.toEntity() = MissionProgressEntity(profileId, missionId, stars, completedAt, attempts, bestIndependenceScore)

fun SettingsEntity.toDomain() = PlayerSettings(profileId, reducedMotion, soundEnabled, highContrast, language)
fun PlayerSettings.toEntity() = SettingsEntity(profileId, reducedMotion, soundEnabled, highContrast, language)

fun DiscoveryEntity.toDomain() = Discovery(id, profileId, kind, refId, label, explanation, createdAt)
fun Discovery.toEntity() = DiscoveryEntity(id, profileId, kind, refId, label, explanation, createdAt)

fun BadgeAwardEntity.toDomain() = BadgeAward(profileId, badgeId, earnedAt)
fun BadgeAward.toEntity() = BadgeAwardEntity(profileId, badgeId, earnedAt)

fun MasteryResultEntity.toDomain() = MasteryCheckResult(profileId, worldId, phase, correctCount, totalCount, takenAt)
fun MasteryCheckResult.toEntity() = MasteryResultEntity(profileId, worldId, phase, correctCount, totalCount, takenAt)

private val telemetryJson = Json { ignoreUnknownKeys = true }

fun TelemetryEvent.toEntity(): TelemetryEventEntity {
    val payload = telemetryJson.encodeToString(TelemetryEvent.serializer(), this)
    val kind = telemetryJson.parseToJsonElement(payload).jsonObject.getValue("kind").jsonPrimitive.content
    return TelemetryEventEntity(id, profileId, kind, ts, payload)
}

fun TelemetryEventEntity.toDomain(): TelemetryEvent =
    telemetryJson.decodeFromString(TelemetryEvent.serializer(), payloadJson)
