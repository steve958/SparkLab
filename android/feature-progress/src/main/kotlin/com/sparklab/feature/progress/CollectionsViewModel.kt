package com.sparklab.feature.progress

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sparklab.content.ContentRepository
import com.sparklab.data.GameRepository
import com.sparklab.data.ProfileRepository
import com.sparklab.engine.content.ContentBundle
import com.sparklab.engine.model.Discovery
import com.sparklab.engine.model.DiscoveryKind
import com.sparklab.engine.model.Molecule
import com.sparklab.engine.model.MissionObjectiveType
import com.sparklab.engine.model.PlayerProfile
import com.sparklab.engine.model.SuccessCondition
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class CollectionsState(
    val loading: Boolean = true,
    val profile: PlayerProfile? = null,
    val content: ContentBundle? = null,
    /** Newest first. */
    val discoveries: List<Discovery> = emptyList(),
    val earnedBadgeIds: Set<String> = emptySet(),
)

/** Data for the Notebook (web /notebook) and Badges (web /badges) screens. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CollectionsViewModel @Inject constructor(
    profileRepository: ProfileRepository,
    gameRepository: GameRepository,
    contentRepository: ContentRepository,
) : ViewModel() {

    private data class ProfileData(val profile: PlayerProfile?, val discoveries: List<Discovery>, val badgeIds: Set<String>)

    val state: StateFlow<CollectionsState> = combine(
        flow { emit(contentRepository.load()) },
        profileRepository.currentProfile.flatMapLatest { p ->
            if (p == null) flowOf(ProfileData(null, emptyList(), emptySet()))
            else combine(gameRepository.observeDiscoveries(p.id), gameRepository.observeBadges(p.id)) { d, b ->
                ProfileData(p, d, b.mapTo(HashSet()) { it.badgeId })
            }
        },
    ) { content, data ->
        CollectionsState(false, data.profile, content, data.discoveries, data.badgeIds)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CollectionsState())

    companion object {
        /**
         * The molecule to picture for a notebook entry (web resolveMolecule):
         * sandbox entries store the moleculeId; build-molecule missions use
         * their target. Atoms and reactions have no single molecule.
         */
        fun moleculeFor(d: Discovery, content: ContentBundle): Molecule? = when (d.kind) {
            DiscoveryKind.SANDBOX_MOLECULE -> content.moleculeById(d.refId)
            DiscoveryKind.MISSION_COMPLETE -> content.missionById(d.refId)
                ?.takeIf { it.objectiveType == MissionObjectiveType.BUILD_MOLECULE }
                ?.let { m ->
                    m.successConditions.filterIsInstance<SuccessCondition.BuildMolecule>().firstOrNull()?.targetMoleculeId
                        ?: m.allowedMolecules.firstOrNull()
                }
                ?.let(content::moleculeById)
            DiscoveryKind.FIRST_ELEMENT_BUILT -> null
        }
    }
}
