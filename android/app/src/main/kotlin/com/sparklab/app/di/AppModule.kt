package com.sparklab.app.di

import android.content.Context
import com.sparklab.content.ContentRepository
import com.sparklab.content.ElementImages
import com.sparklab.core.ui.sound.SoundEffects
import com.sparklab.data.AdultSessionStore
import com.sparklab.data.DataManagementRepository
import com.sparklab.data.GameRepository
import com.sparklab.data.ParentAccountRepository
import com.sparklab.data.ProfileRepository
import com.sparklab.data.SettingsRepository
import com.sparklab.data.db.SparkLabDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * App-wide singletons. Library modules (:content, :data) stay free of Hilt;
 * everything is wired here.
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides @Singleton
    fun contentRepository(@ApplicationContext context: Context) = ContentRepository(context.assets)

    @Provides @Singleton
    fun elementImages(@ApplicationContext context: Context) = ElementImages(context.assets)

    @Provides @Singleton
    fun soundEffects(@ApplicationContext context: Context) = SoundEffects(context)

    @Provides @Singleton
    fun database(@ApplicationContext context: Context) = SparkLabDatabase.create(context)

    @Provides @Singleton
    fun parentAccountRepository(db: SparkLabDatabase) = ParentAccountRepository(db)

    @Provides @Singleton
    fun adultSessionStore() = AdultSessionStore()

    @Provides @Singleton
    fun dataManagementRepository(db: SparkLabDatabase, profiles: ProfileRepository, sessions: AdultSessionStore) =
        DataManagementRepository(db, profiles, sessions)

    @Provides @Singleton
    fun settingsRepository(db: SparkLabDatabase) = SettingsRepository(db)

    @Provides @Singleton
    fun gameRepository(db: SparkLabDatabase) = GameRepository(db)

    @Provides @Singleton
    fun profileRepository(@ApplicationContext context: Context, db: SparkLabDatabase) = ProfileRepository(context, db)
}
