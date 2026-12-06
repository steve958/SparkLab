package com.sparklab.data

import com.sparklab.data.db.SparkLabDatabase
import com.sparklab.data.db.toDomain
import com.sparklab.engine.game.SceneHistory
import com.sparklab.engine.model.BadgeAward
import com.sparklab.engine.model.Discovery
import com.sparklab.engine.model.MasteryCheckResult
import com.sparklab.engine.model.MissionProgress
import com.sparklab.engine.model.PlayerProfile
import com.sparklab.engine.model.PlayerSettings
import com.sparklab.engine.model.SceneState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * Parent data controls (web lib/db.ts exportAllData / deleteAllData).
 *
 * The export uses the web's JSON shape: the same top-level keys and the
 * same field names and enum spellings (e.g. "8-10", "mission-complete").
 * Saves are written like the web's autosave rows, with the scene in
 * `sceneState` and empty undo/redo stacks (the web saves them empty too).
 * Parent accounts and telemetry are excluded, as on the web.
 */
class DataManagementRepository(
    private val db: SparkLabDatabase,
    private val profileRepository: ProfileRepository,
    private val sessions: AdultSessionStore,
) {
    private val json = Json { prettyPrint = true; encodeDefaults = true }
    private val historyJson = Json { ignoreUnknownKeys = true }

    suspend fun exportJson(): String = withContext(Dispatchers.IO) {
        fun <T> rows(serializer: KSerializer<T>, items: List<T>): JsonElement =
            json.encodeToJsonElement(ListSerializer(serializer), items)

        val saves = db.saves().all().mapNotNull { slot ->
            val scene = runCatching { historyJson.decodeFromString(SceneHistory.serializer(), slot.historyJson).scene }.getOrNull()
                ?: return@mapNotNull null
            buildJsonObject {
                put("profileId", slot.profileId)
                put("missionId", slot.missionId)
                put("sceneState", json.encodeToJsonElement(SceneState.serializer(), scene))
                putJsonArray("undoStack") {}
                putJsonArray("redoStack") {}
                put("timestamp", slot.timestamp)
            }
        }
        val root = buildJsonObject {
            put("profiles", rows(PlayerProfile.serializer(), db.profiles().all().map { it.toDomain() }))
            put("progress", rows(MissionProgress.serializer(), db.progress().all().map { it.toDomain() }))
            put("saves", JsonArray(saves))
            put("settings", rows(PlayerSettings.serializer(), db.settings().all().map { it.toDomain() }))
            put("discoveries", rows(Discovery.serializer(), db.discoveries().all().map { it.toDomain() }))
            put("badges", rows(BadgeAward.serializer(), db.badges().all().map { it.toDomain() }))
            put("masteryResults", rows(MasteryCheckResult.serializer(), db.mastery().all().map { it.toDomain() }))
        }
        json.encodeToString(JsonElement.serializer(), root)
    }

    /** Wipes every table (including parent accounts and telemetry), the selected player and the adult session. */
    suspend fun deleteAll() {
        withContext(Dispatchers.IO) { db.clearAllTables() }
        profileRepository.select(null)
        profileRepository.resetDeviceHints()
        sessions.signOut()
    }
}
