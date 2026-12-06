package com.sparklab.feature.progress

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sparklab.content.ContentRepository
import com.sparklab.data.GameRepository
import com.sparklab.data.ProfileRepository
import com.sparklab.engine.content.ContentBundle
import com.sparklab.engine.model.MasteryCheckResult
import com.sparklab.engine.model.MasteryPhase
import com.sparklab.engine.model.MissionProgress
import com.sparklab.engine.model.PlayerProfile
import com.sparklab.engine.model.TelemetryEvent
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class WorldsState(
    val loading: Boolean = true,
    val content: ContentBundle? = null,
    val profile: PlayerProfile? = null,
    val progress: List<MissionProgress> = emptyList(),
    val mastery: List<MasteryCheckResult> = emptyList(),
)

/** Shared by the world map (web WorldMap) and the mission browser (web MissionBrowser). */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class WorldsViewModel @Inject constructor(
    profileRepository: ProfileRepository,
    private val gameRepository: GameRepository,
    contentRepository: ContentRepository,
) : ViewModel() {

    private data class PlayerData(val profile: PlayerProfile?, val progress: List<MissionProgress>, val mastery: List<MasteryCheckResult>)

    val state: StateFlow<WorldsState> = combine(
        flow { emit(contentRepository.load()) },
        profileRepository.currentProfile.flatMapLatest { p ->
            if (p == null) flowOf(PlayerData(null, gameRepository.guestProgress.toList(), emptyList()))
            else combine(gameRepository.progress(p.id), gameRepository.observeMastery(p.id)) { pr, m -> PlayerData(p, pr, m) }
        },
    ) { content, data -> WorldsState(false, content, data.profile, data.progress, data.mastery) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WorldsState())

    /** Web MissionBrowser.onFinish: save the result and record a mastery_check event. */
    fun recordMastery(worldId: String, phase: MasteryPhase, correct: Int, total: Int) {
        val profile = state.value.profile ?: return
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            gameRepository.saveMastery(MasteryCheckResult(profile.id, worldId, phase, correct, total, now))
            gameRepository.record(TelemetryEvent.MasteryCheck(GameRepository.newEventId(), profile.id, now, worldId, phase, correct, total))
        }
    }
}
