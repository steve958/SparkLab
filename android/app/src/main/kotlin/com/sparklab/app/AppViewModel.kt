package com.sparklab.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sparklab.content.ContentRepository
import com.sparklab.core.ui.sound.SoundEffects
import com.sparklab.data.ProfileRepository
import com.sparklab.data.SettingsRepository
import com.sparklab.engine.model.PlayerSettings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import com.sparklab.engine.content.ContentBundle
import com.sparklab.engine.content.ContentLocalizer
import java.util.Locale
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface ContentState {
    data object Loading : ContentState
    data class Ready(val content: ContentBundle) : ContentState
    data class Failed(val message: String) : ContentState
}

/**
 * Activity-scoped state shared by all screens: the content bundle and the
 * content localizer. Per-feature ViewModels (GameViewModel = port of gameStore,
 * ProgressViewModel = port of progressStore) come with each feature port.
 */
@HiltViewModel
class AppViewModel @Inject constructor(
    private val contentRepository: ContentRepository,
    profileRepository: ProfileRepository,
    settingsRepository: SettingsRepository,
    sounds: SoundEffects,
) : ViewModel() {

    /** The current player's settings (null without a profile): drives theme contrast and reduced motion. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val settings: StateFlow<PlayerSettings?> = profileRepository.currentProfile
        .flatMapLatest { p -> if (p == null) flowOf(null) else settingsRepository.observe(p.id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _content = MutableStateFlow<ContentState>(ContentState.Loading)
    val content: StateFlow<ContentState> = _content.asStateFlow()

    init {
        loadContent()
        // Settings → Sound and Reduced motion drive the sound player, as
        // audio.setEnabled / setReducedMotion do on the web. Guests get the
        // defaults (sound on, full volume).
        viewModelScope.launch {
            settings.collect { s ->
                sounds.enabled = s?.soundEnabled ?: true
                sounds.reducedMotion = s?.reducedMotion ?: false
            }
        }
    }

    suspend fun localizer(locale: Locale): ContentLocalizer = contentRepository.localizer(locale)

    fun loadContent() {
        _content.value = ContentState.Loading
        viewModelScope.launch {
            _content.value = runCatching { contentRepository.load() }
                .fold(
                    onSuccess = { ContentState.Ready(it) },
                    onFailure = { ContentState.Failed(it.message ?: it.toString()) },
                )
        }
    }
}
