package com.sparklab.feature.parent

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sparklab.data.ProfileRepository
import com.sparklab.data.SettingsRepository
import com.sparklab.engine.model.PlayerSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

/** Loading → no profile → the profile's settings. */
sealed interface SettingsUiState {
    data object Loading : SettingsUiState
    data object NoProfile : SettingsUiState
    data class Ready(val settings: PlayerSettings) : SettingsUiState
}

/**
 * Every language the web offers (settings/page.tsx), endonyms as labels. The
 * picker shows only those this build ships (R.array.shipped_locales, from
 * gradle.properties `sparklab.shippedLocales`).
 */
val APP_LANGUAGES = listOf("en" to "English", "es" to "Español", "fr" to "Français", "de" to "Deutsch", "sr-Latn" to "Srpski")

/** Port of the web settings page: per-profile toggles and the app language. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SettingsViewModel @Inject constructor(
    profileRepository: ProfileRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    val state: StateFlow<SettingsUiState> = profileRepository.currentProfile
        .flatMapLatest { p ->
            if (p == null) flowOf(SettingsUiState.NoProfile)
            else settingsRepository.observe(p.id).map { SettingsUiState.Ready(it) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState.Loading)

    private fun update(change: (PlayerSettings) -> PlayerSettings) {
        val current = (state.value as? SettingsUiState.Ready)?.settings ?: return
        viewModelScope.launch { settingsRepository.update(change(current)) }
    }

    fun setSound(on: Boolean) = update { it.copy(soundEnabled = on) }
    fun setReducedMotion(on: Boolean) = update { it.copy(reducedMotion = on) }
    fun setHighContrast(on: Boolean) = update { it.copy(highContrast = on) }

    /**
     * Like the web, the language is app-wide (i18next there, per-app locale
     * here) and also recorded on the current profile. Changing it recreates
     * the activity with the new locale.
     */
    fun setLanguage(tag: String) {
        val current = (state.value as? SettingsUiState.Ready)?.settings
        viewModelScope.launch {
            if (current != null) settingsRepository.update(current.copy(language = tag))
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
        }
    }

    companion object {
        /** The language shown as selected: the per-app choice, else the closest match to the device locale. */
        fun selectedLanguage(deviceLocale: Locale, languages: List<Pair<String, String>> = APP_LANGUAGES): String {
            val chosen = AppCompatDelegate.getApplicationLocales().toLanguageTags()
            if (chosen.isNotEmpty()) {
                languages.firstOrNull { it.first.equals(chosen, ignoreCase = true) }?.let { return it.first }
                if (chosen.startsWith("sr") && languages.any { it.first == "sr-Latn" }) return "sr-Latn"
            }
            val lang = deviceLocale.language
            return when {
                lang == "sr" && languages.any { it.first == "sr-Latn" } -> "sr-Latn"
                languages.any { it.first == lang } -> lang
                else -> "en"
            }
        }
    }
}
