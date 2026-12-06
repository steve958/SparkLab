package com.sparklab.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.sparklab.engine.model.DiscoveryKind
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profiles ORDER BY createdAt") suspend fun all(): List<ProfileEntity>

    @Query("SELECT * FROM profiles ORDER BY createdAt")
    fun observeAll(): Flow<List<ProfileEntity>>

    @Query("SELECT * FROM profiles WHERE id = :id")
    suspend fun get(id: String): ProfileEntity?

    @Upsert
    suspend fun upsert(profile: ProfileEntity)

    @Query("DELETE FROM profiles WHERE id = :id") suspend fun deleteRow(id: String)
    @Query("DELETE FROM progress WHERE profileId = :id") suspend fun deleteProgress(id: String)
    @Query("DELETE FROM saves WHERE profileId = :id") suspend fun deleteSaves(id: String)
    @Query("DELETE FROM settings WHERE profileId = :id") suspend fun deleteSettings(id: String)
    @Query("DELETE FROM discoveries WHERE profileId = :id") suspend fun deleteDiscoveries(id: String)
    @Query("DELETE FROM badges WHERE profileId = :id") suspend fun deleteBadges(id: String)
    @Query("DELETE FROM mastery_results WHERE profileId = :id") suspend fun deleteMastery(id: String)
    @Query("DELETE FROM telemetry WHERE profileId = :id") suspend fun deleteTelemetry(id: String)

    /** Same cascade as the web's deleteProfile(). */
    @Transaction
    suspend fun deleteProfileCascade(id: String) {
        deleteRow(id)
        deleteProgress(id)
        deleteSaves(id)
        deleteSettings(id)
        deleteDiscoveries(id)
        deleteBadges(id)
        deleteMastery(id)
        deleteTelemetry(id)
    }
}

@Dao
interface ProgressDao {
    @Query("SELECT * FROM progress") fun observeAll(): Flow<List<MissionProgressEntity>>
    @Query("SELECT * FROM progress") suspend fun all(): List<MissionProgressEntity>

    @Query("SELECT * FROM progress WHERE profileId = :profileId")
    fun observeForProfile(profileId: String): Flow<List<MissionProgressEntity>>

    @Query("SELECT * FROM progress WHERE profileId = :profileId AND missionId = :missionId")
    suspend fun get(profileId: String, missionId: String): MissionProgressEntity?

    @Upsert
    suspend fun upsert(progress: MissionProgressEntity)
}

@Dao
interface SaveSlotDao {
    @Query("SELECT * FROM saves") suspend fun all(): List<SaveSlotEntity>

    @Query("SELECT * FROM saves WHERE profileId = :profileId AND missionId = :missionId")
    suspend fun get(profileId: String, missionId: String): SaveSlotEntity?

    @Upsert
    suspend fun upsert(slot: SaveSlotEntity)

    @Query("DELETE FROM saves WHERE profileId = :profileId AND missionId = :missionId")
    suspend fun delete(profileId: String, missionId: String)
}

@Dao
interface SettingsDao {
    @Query("SELECT * FROM settings") suspend fun all(): List<SettingsEntity>

    @Query("SELECT * FROM settings WHERE profileId = :profileId")
    fun observe(profileId: String): Flow<SettingsEntity?>

    @Upsert
    suspend fun upsert(settings: SettingsEntity)
}

@Dao
interface DiscoveryDao {
    @Query("SELECT * FROM discoveries ORDER BY createdAt") suspend fun all(): List<DiscoveryEntity>

    @Query("SELECT * FROM discoveries WHERE profileId = :profileId ORDER BY createdAt DESC")
    fun observeForProfile(profileId: String): Flow<List<DiscoveryEntity>>

    @Query("SELECT COUNT(*) > 0 FROM discoveries WHERE profileId = :profileId AND kind = :kind AND refId = :refId")
    suspend fun exists(profileId: String, kind: DiscoveryKind, refId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(discovery: DiscoveryEntity)
}

@Dao
interface BadgeDao {
    @Query("SELECT * FROM badges") suspend fun all(): List<BadgeAwardEntity>

    @Query("SELECT * FROM badges WHERE profileId = :profileId ORDER BY earnedAt")
    fun observeForProfile(profileId: String): Flow<List<BadgeAwardEntity>>

    /** Awards are permanent: re-awarding keeps the original timestamp. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun award(award: BadgeAwardEntity): Long
}

@Dao
interface MasteryDao {
    @Query("SELECT * FROM mastery_results") suspend fun all(): List<MasteryResultEntity>

    @Query("SELECT * FROM mastery_results WHERE profileId = :profileId")
    fun observeForProfile(profileId: String): Flow<List<MasteryResultEntity>>

    @Upsert
    suspend fun upsert(result: MasteryResultEntity)
}

@Dao
interface ParentDao {
    @Query("SELECT COUNT(*) > 0 FROM parents")
    suspend fun hasAny(): Boolean

    @Query("SELECT * FROM parents WHERE email = :email")
    suspend fun get(email: String): ParentAccountEntity?

    @Upsert
    suspend fun upsert(account: ParentAccountEntity)

    @Query("DELETE FROM parents WHERE email = :email")
    suspend fun delete(email: String)
}

@Dao
interface TelemetryDao {
    /** Newest first, like the web's getEventsForProfile. */
    @Query("SELECT * FROM telemetry WHERE profileId = :profileId AND ts >= :since ORDER BY ts DESC")
    suspend fun forProfileSince(profileId: String, since: Long): List<TelemetryEventEntity>

    @Query("DELETE FROM telemetry WHERE profileId = :profileId")
    suspend fun deleteForProfile(profileId: String): Int

    @Insert
    suspend fun insert(event: TelemetryEventEntity)

    @Query("SELECT * FROM telemetry WHERE profileId = :profileId ORDER BY ts")
    suspend fun forProfile(profileId: String): List<TelemetryEventEntity>

    /** 90-day rolling retention; returns rows deleted. */
    @Query("DELETE FROM telemetry WHERE ts < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long): Int
}
