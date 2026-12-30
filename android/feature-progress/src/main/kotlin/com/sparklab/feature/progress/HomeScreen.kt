package com.sparklab.feature.progress

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sparklab.core.ui.components.LoadingBox
import com.sparklab.engine.content.ContentLocalizer
import kotlinx.coroutines.launch

/** Where the home screen can send the player. */
enum class HomeDestination { WORLDS, SANDBOX, PERIODIC_TABLE, NOTEBOOK, BADGES, SETTINGS, DASHBOARD }

/**
 * The home route. Port of the web's src/app/page.tsx:
 * no current profile → ProfileSelector; first run → OnboardingIntro;
 * otherwise → LabHub. Shows a spinner until profiles have loaded
 * (web ProfileBootstrap).
 */
@Composable
fun HomeScreen(
    localizer: ContentLocalizer,
    onNavigate: (HomeDestination) -> Unit,
    onPlayMission: (missionId: String) -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val current = state.current

    when {
        state.loading -> LoadingBox()
        current == null -> ProfileSelectorScreen(
            profiles = state.profiles,
            onSelect = viewModel::select,
            onCreate = viewModel::create,
            onDelete = viewModel::delete,
        )
        state.needsOnboarding -> OnboardingIntroScreen(
            name = current.name,
            onStart = { scope.launch { viewModel.firstMissionForOnboarding()?.let(onPlayMission) } },
            onSkip = viewModel::skipOnboarding,
        )
        else -> LabHubScreen(
            profile = current,
            stats = state.stats,
            quest = state.currentQuest,
            localizer = localizer,
            content = state.content,
            onPlayMission = onPlayMission,
            onNavigate = onNavigate,
            onSwitchPlayer = viewModel::switchPlayer,
        )
    }
}
