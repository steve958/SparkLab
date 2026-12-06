package com.sparklab.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.sparklab.data.db.SparkLabDatabase
import com.sparklab.data.db.toDomain
import com.sparklab.data.db.toEntity
import com.sparklab.engine.model.PlayerProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

private val Context.sessionStore by preferencesDataStore(name = "sparklab_session")

/**
 * Profiles plus the "currently selected profile" (the web keeps that id in
 * localStorage under `sparklab_selected_profile`; here it's DataStore).
 * Starting point for the port of src/store/progressStore.ts.
 */
class ProfileRepository(
    private val context: Context,
    private val db: SparkLabDatabase,
) {
    private val selectedKey = stringPreferencesKey("selected_profile")
    private val zoomTutorialKey = booleanPreferencesKey("zoom_tutorial_dismissed")

    val profiles: Flow<List<PlayerProfile>> = db.profiles().observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun profilesSnapshot(): List<PlayerProfile> = db.profiles().all().map { it.toDomain() }

    val selectedProfileId: Flow<String?> = context.sessionStore.data.map { it[selectedKey] }

    /** The selected profile, or null (no profile yet / guest play). */
    val currentProfile: Flow<PlayerProfile?> =
        combine(profiles, selectedProfileId) { all, id -> all.firstOrNull { it.id == id } }

    suspend fun select(profileId: String?) {
        context.sessionStore.edit { prefs ->
            if (profileId == null) prefs.remove(selectedKey) else prefs[selectedKey] = profileId
        }
    }

    /**
     * The zoom-tutorial card was dismissed (tapped away or the player zoomed
     * in). Device-wide, like the web's localStorage key
     * `sparklab_zoom_tutorial_dismissed`.
     */
    val zoomTutorialDismissed: Flow<Boolean> = context.sessionStore.data.map { it[zoomTutorialKey] == true }

    suspend fun dismissZoomTutorial() {
        context.sessionStore.edit { it[zoomTutorialKey] = true }
    }

    /** Forget device-wide hints (used by "delete all data"). */
    suspend fun resetDeviceHints() {
        context.sessionStore.edit { it.remove(zoomTutorialKey) }
    }

    suspend fun save(profile: PlayerProfile) = db.profiles().upsert(profile.toEntity())

    /** Web ProfileSelector.handleCreate: save, then make it the current player. */
    suspend fun create(profile: PlayerProfile) {
        save(profile)
        select(profile.id)
    }

    /** Web progressStore.markOnboardingComplete: no-op unless the flag is explicitly false. */
    suspend fun markOnboardingComplete(profileId: String) {
        val profile = db.profiles().get(profileId)?.toDomain() ?: return
        if (profile.onboardingCompleted == false) save(profile.copy(onboardingCompleted = true))
    }

    suspend fun delete(profileId: String) {
        db.profiles().deleteProfileCascade(profileId)
        context.sessionStore.edit { prefs -> if (prefs[selectedKey] == profileId) prefs.remove(selectedKey) }
    }
}
