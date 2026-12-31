package com.sparklab.feature.progress

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sparklab.content.ContentRepository
import com.sparklab.data.GameRepository
import com.sparklab.data.ProfileRepository
import com.sparklab.engine.content.ContentBundle
import com.sparklab.engine.game.Progression
import com.sparklab.engine.model.AgeBand
import com.sparklab.engine.model.Discovery
import com.sparklab.engine.model.Mission
import com.sparklab.engine.model.MissionProgress
import com.sparklab.engine.model.PlayerProfile
import com.sparklab.engine.model.World
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class Quest(val mission: Mission, val world: World)

/** Per-profile numbers and lists shown on the Lab Hub. */
data class LabStats(
    val progress: List<MissionProgress> = emptyList(),
    val discoveries: List<Discovery> = emptyList(),
    val badgeCount: Int = 0,
) {
    val totalStars get() = progress.sumOf { it.stars }
    val completedMissions get() = progress.count { it.stars > 0 }
}

data class HomeState(
    /** True until profiles and content are loaded (web ProfileBootstrap spinner). */
    val loading: Boolean = true,
    val profiles: List<PlayerProfile> = emptyList(),
    val current: PlayerProfile? = null,
    val stats: LabStats = LabStats(),
    val currentQuest: Quest? = null,
    val content: ContentBundle? = null,
) {
    /** New profiles start with onboardingCompleted = false; null (legacy) counts as done. */
    val needsOnboarding get() = current?.onboardingCompleted == false
}

/**
 * State for the home route: who is playing (web ProfileSelector +
 * progressStore profile actions), first-run onboarding (OnboardingIntro)
 * and the Lab Hub dashboard (LabHub).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val profileRepository: ProfileRepository,
    private val gameRepository: GameRepository,
    private val contentRepository: ContentRepository,
) : ViewModel() {

    private val content = contentRepository.localized

    private val stats = profileRepository.currentProfile.flatMapLatest { profile ->
        if (profile == null) flowOf(LabStats())
        else combine(
            gameRepository.progress(profile.id),
            gameRepository.observeDiscoveries(profile.id),
            gameRepository.observeBadges(profile.id),
        ) { progress, discoveries, badges -> LabStats(progress, discoveries, badges.size) }
    }

    val state: StateFlow<HomeState> = combine(
        content, profileRepository.profiles, profileRepository.currentProfile, stats,
    ) { bundle, profiles, current, stats ->
        HomeState(
            loading = false,
            profiles = profiles,
            current = current,
            stats = stats,
            currentQuest = currentQuest(bundle, stats.progress, current?.ageBand),
            content = bundle,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

    fun select(profileId: String) = viewModelScope.launch { profileRepository.select(profileId) }

    /** Android addition: the web has no way back to "Who is playing?" once a profile is chosen. */
    fun switchPlayer() = viewModelScope.launch { profileRepository.select(null) }

    fun create(name: String, ageBand: AgeBand, color: String, accessory: String) = viewModelScope.launch {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return@launch
        profileRepository.create(
            PlayerProfile(
                id = UUID.randomUUID().toString(),
                name = trimmed,
                avatar = "default",
                createdAt = System.currentTimeMillis(),
                ageBand = ageBand,
                onboardingCompleted = false,
                avatarColor = color,
                avatarAccessory = accessory,
            ),
        )
    }

    fun delete(profileId: String) = viewModelScope.launch { profileRepository.delete(profileId) }

    fun skipOnboarding() {
        val id = state.value.current?.id ?: return
        viewModelScope.launch { profileRepository.markOnboardingComplete(id) }
    }

    /**
     * "Let's go": the first mission to open, or null when it doesn't exist
     * (then onboarding is simply marked complete, as on the web).
     */
    suspend fun firstMissionForOnboarding(): String? {
        val bundle = contentRepository.load()
        if (bundle.missionById(FIRST_MISSION_ID) != null) return FIRST_MISSION_ID
        state.value.current?.id?.let { profileRepository.markOnboardingComplete(it) }
        return null
    }

    private companion object {
        /** Same as the web's OnboardingIntro. */
        const val FIRST_MISSION_ID = "f01_build_h_atom"

        /**
         * Web LabHub: first unlocked mission without stars, worlds in authored order. The advanced
         * world comes first for 15+ players and is never suggested to younger ones (they can still open it).
         */
        fun currentQuest(content: ContentBundle, progress: List<MissionProgress>, ageBand: AgeBand?): Quest? {
            val (advanced, core) = content.worlds.partition { it.ageBand == AgeBand.AGES_15_16 }
            for (world in if (ageBand == AgeBand.AGES_15_16) advanced + core else core) {
                for (mission in content.missions.filter { it.worldId == world.worldId }) {
                    if (!Progression.isMissionUnlocked(mission, progress)) continue
                    val stars = progress.firstOrNull { it.missionId == mission.missionId }?.stars ?: 0
                    if (stars == 0) return Quest(mission, world)
                }
            }
            return null
        }
    }
}
