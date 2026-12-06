package com.sparklab.data

import com.sparklab.data.db.SparkLabDatabase
import com.sparklab.data.db.toDomain
import com.sparklab.data.db.toEntity
import com.sparklab.engine.model.PlayerSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Per-profile settings (web progressStore.loadSettings / updateSettings).
 * A profile without a stored row gets the web's defaults: sound on,
 * reduced motion off, high contrast off, language "en".
 */
class SettingsRepository(private val db: SparkLabDatabase) {

    fun observe(profileId: String): Flow<PlayerSettings> =
        db.settings().observe(profileId).map { it?.toDomain() ?: PlayerSettings(profileId) }

    suspend fun update(settings: PlayerSettings) = db.settings().upsert(settings.toEntity())
}
