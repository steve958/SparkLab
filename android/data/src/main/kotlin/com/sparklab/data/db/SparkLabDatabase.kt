package com.sparklab.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Android equivalent of the web's Dexie database (SparkLabDB, schema v5).
 * Room starts at version 1 with all nine stores; future changes need a
 * Migration plus the exported schema in data/schemas/.
 */
@Database(
    entities = [
        ProfileEntity::class,
        MissionProgressEntity::class,
        SaveSlotEntity::class,
        SettingsEntity::class,
        DiscoveryEntity::class,
        BadgeAwardEntity::class,
        MasteryResultEntity::class,
        ParentAccountEntity::class,
        TelemetryEventEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class SparkLabDatabase : RoomDatabase() {
    abstract fun profiles(): ProfileDao
    abstract fun progress(): ProgressDao
    abstract fun saves(): SaveSlotDao
    abstract fun settings(): SettingsDao
    abstract fun discoveries(): DiscoveryDao
    abstract fun badges(): BadgeDao
    abstract fun mastery(): MasteryDao
    abstract fun parents(): ParentDao
    abstract fun telemetry(): TelemetryDao

    companion object {
        const val NAME = "sparklab.db"

        fun create(context: Context): SparkLabDatabase =
            Room.databaseBuilder(context.applicationContext, SparkLabDatabase::class.java, NAME).build()
    }
}
