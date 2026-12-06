package com.sparklab.data

import kotlinx.coroutines.launch
import com.sparklab.data.db.BadgeAwardEntity
import com.sparklab.data.db.SaveSlotEntity
import com.sparklab.data.db.SparkLabDatabase
import com.sparklab.data.db.toDomain
import com.sparklab.data.db.toEntity
import com.sparklab.engine.game.SceneHistory
import com.sparklab.engine.model.BadgeAward
import com.sparklab.engine.model.Discovery
import com.sparklab.engine.model.DiscoveryKind
import com.sparklab.engine.model.MasteryCheckResult
import com.sparklab.engine.model.MissionProgress
import com.sparklab.engine.model.TelemetryEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Per-profile game data: progress, autosave, notebook discoveries, badges
 * and telemetry. Android counterpart of the progress/discovery/badge parts
 * of the web's progressStore + lib/db.ts + lib/telemetry.ts.
 */
class GameRepository(private val db: SparkLabDatabase) {

    private val json = Json { ignoreUnknownKeys = true }

    // --- Progress ------------------------------------------------------------

    fun progress(profileId: String): Flow<List<MissionProgress>> =
        db.progress().observeForProfile(profileId).map { list -> list.map { it.toDomain() } }

    /** Every profile's progress (grown-up dashboard). */
    fun allProgress(): Flow<List<MissionProgress>> = db.progress().observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun progressSnapshot(profileId: String): List<MissionProgress> = progress(profileId).first()

    suspend fun missionProgress(profileId: String, missionId: String): MissionProgress? =
        db.progress().get(profileId, missionId)?.toDomain()

    suspend fun saveProgress(progress: MissionProgress) = db.progress().upsert(progress.toEntity())

    /**
     * Guest play (no profile): progress kept in memory for the app session
     * only, so next-mission / best-star logic works across missions.
     */
    val guestProgress: MutableList<MissionProgress> = java.util.Collections.synchronizedList(mutableListOf())

    // --- Autosave ------------------------------------------------------------

    suspend fun saveScene(profileId: String, missionId: String, history: SceneHistory, now: Long = System.currentTimeMillis()) {
        db.saves().upsert(SaveSlotEntity(profileId, missionId, json.encodeToString(SceneHistory.serializer(), history), now))
    }

    /** Drop a mission's autosave (after it's completed, so it never comes back pre-built). */
    suspend fun deleteScene(profileId: String, missionId: String) = db.saves().delete(profileId, missionId)

    suspend fun loadScene(profileId: String, missionId: String): SceneHistory? =
        db.saves().get(profileId, missionId)?.let { runCatching { json.decodeFromString(SceneHistory.serializer(), it.historyJson) }.getOrNull() }

    // --- Notebook ------------------------------------------------------------

    /** Newest first, like the web's notebook / lab hub. */
    fun observeDiscoveries(profileId: String): Flow<List<Discovery>> =
        db.discoveries().observeForProfile(profileId).map { list -> list.map { it.toDomain() } }

    suspend fun discoveries(profileId: String): List<Discovery> = observeDiscoveries(profileId).first()

    /** Same dedupe as the web's addDiscoveryRecord: one entry per (kind, refId). Returns null if it already existed. */
    suspend fun addDiscovery(
        profileId: String,
        kind: DiscoveryKind,
        refId: String,
        label: String,
        explanation: String,
        now: Long = System.currentTimeMillis(),
    ): Discovery? {
        if (db.discoveries().exists(profileId, kind, refId)) return null
        val discovery = Discovery(UUID.randomUUID().toString(), profileId, kind, refId, label, explanation, now)
        db.discoveries().insert(discovery.toEntity())
        return discovery
    }

    // --- Badges --------------------------------------------------------------

    fun observeBadges(profileId: String): Flow<List<BadgeAward>> =
        db.badges().observeForProfile(profileId).map { list -> list.map { it.toDomain() } }

    suspend fun badges(profileId: String): List<BadgeAward> = observeBadges(profileId).first()

    /** Returns the award if new, null if the badge was already earned. */
    suspend fun awardBadge(profileId: String, badgeId: String, now: Long = System.currentTimeMillis()): BadgeAward? {
        val inserted = db.badges().award(BadgeAwardEntity(profileId, badgeId, now))
        return if (inserted == -1L) null else BadgeAward(profileId, badgeId, now)
    }

    // --- Mastery checks ---------------------------------------------------

    fun observeMastery(profileId: String): Flow<List<MasteryCheckResult>> =
        db.mastery().observeForProfile(profileId).map { list -> list.map { it.toDomain() } }

    /** One result per (profile, world, phase); retaking overwrites, as on the web (Dexie put). */
    suspend fun saveMastery(result: MasteryCheckResult) = db.mastery().upsert(result.toEntity())

    // --- Telemetry (on-device only, 90-day retention) ------------------------

    @Volatile private var lastPruneAt = 0L

    /** Web recordEvent: insert, then prune expired rows at most every 5 minutes. */
    suspend fun record(event: TelemetryEvent) {
        db.telemetry().insert(event.toEntity())
        val now = System.currentTimeMillis()
        if (now - lastPruneAt >= PRUNE_THROTTLE_MS) {
            lastPruneAt = now
            pruneTelemetry(now)
        }
    }

    /**
     * Record from a place whose own scope is ending (a ViewModel's
     * onCleared, for mission_abandon): runs on the repository's scope,
     * which lives as long as the app.
     */
    fun recordDetached(event: TelemetryEvent) {
        detachedScope.launch { runCatching { record(event) } }
    }

    private val detachedScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    suspend fun eventsSince(profileId: String, since: Long): List<TelemetryEvent> =
        db.telemetry().forProfileSince(profileId, since).map { it.toDomain() }

    suspend fun clearTelemetry(profileId: String): Int = db.telemetry().deleteForProfile(profileId)

    suspend fun pruneTelemetry(now: Long = System.currentTimeMillis()): Int =
        db.telemetry().deleteOlderThan(now - TelemetryEvent.RETENTION_MS)

    companion object {
        private const val PRUNE_THROTTLE_MS = 5 * 60 * 1000L
        fun newEventId(): String = UUID.randomUUID().toString()
    }
}
