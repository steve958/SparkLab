package com.sparklab.app.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.sparklab.engine.content.ContentBundle
import com.sparklab.engine.content.ContentLocalizer
import com.sparklab.feature.game.GameScreen
import com.sparklab.feature.game.SandboxScreen
import com.sparklab.feature.parent.DashboardScreen
import com.sparklab.feature.parent.PrivacyScreen
import com.sparklab.feature.parent.SettingsScreen
import com.sparklab.feature.periodic.PeriodicTableScreen
import com.sparklab.feature.progress.BadgesScreen
import com.sparklab.feature.progress.HomeDestination
import com.sparklab.feature.progress.HomeScreen
import com.sparklab.feature.progress.NotebookScreen
import com.sparklab.feature.progress.MissionBrowserScreen
import com.sparklab.feature.progress.WorldMapScreen
import kotlinx.serialization.Serializable

// One destination per web route (src/app/*). /cms is intentionally not ported.
@Serializable data object HomeRoute          // /
@Serializable data object WorldsRoute        // /worlds
@Serializable data class WorldRoute(val worldId: String) // /worlds?world=
@Serializable data class GameRoute(val missionId: String) // /game?mission=
@Serializable data object SandboxRoute       // /sandbox
@Serializable data object PeriodicTableRoute // /periodic-table
@Serializable data object NotebookRoute      // /notebook
@Serializable data object BadgesRoute        // /badges
@Serializable data object SettingsRoute      // /settings
@Serializable data object DashboardRoute     // /dashboard (behind the parent gate)
@Serializable data object PrivacyRoute       // /privacy

@Composable
fun SparkLabNavHost(
    content: ContentBundle,
    localizer: ContentLocalizer,
    navController: NavHostController = rememberNavController(),
) {
    val back: () -> Unit = { navController.popBackStack() }

    NavHost(navController = navController, startDestination = HomeRoute) {
        composable<HomeRoute> {
            HomeScreen(localizer = localizer, onPlayMission = { navController.navigate(GameRoute(it)) }, onNavigate = { dest ->
                navController.navigate(
                    when (dest) {
                        HomeDestination.WORLDS -> WorldsRoute
                        HomeDestination.SANDBOX -> SandboxRoute
                        HomeDestination.PERIODIC_TABLE -> PeriodicTableRoute
                        HomeDestination.NOTEBOOK -> NotebookRoute
                        HomeDestination.BADGES -> BadgesRoute
                        HomeDestination.SETTINGS -> SettingsRoute
                        HomeDestination.DASHBOARD -> DashboardRoute
                    },
                )
            })
        }
        composable<WorldsRoute> {
            WorldMapScreen(localizer = localizer, onOpenWorld = { navController.navigate(WorldRoute(it)) }, onBack = back)
        }
        composable<WorldRoute> { entry ->
            MissionBrowserScreen(
                worldId = entry.toRoute<WorldRoute>().worldId,
                localizer = localizer,
                onPlayMission = { navController.navigate(GameRoute(it)) },
                onBack = back,
            )
        }
        composable<GameRoute> { entry ->
            GameScreen(
                missionId = entry.toRoute<GameRoute>().missionId,
                localizer = localizer,
                onBack = back,
                onNextMission = { next ->
                    navController.navigate(GameRoute(next)) {
                        popUpTo<GameRoute> { inclusive = true }
                    }
                },
            )
        }
        composable<SandboxRoute> { SandboxScreen(localizer = localizer, onBack = back) }
        composable<PeriodicTableRoute> { PeriodicTableScreen(content = content, onBack = back) }
        composable<NotebookRoute> { NotebookScreen(onBack = back, onPickMission = { navController.navigate(WorldsRoute) }) }
        composable<BadgesRoute> { BadgesScreen(onBack = back) }
        composable<SettingsRoute> { SettingsScreen(onBack = back, onOpenPrivacy = { navController.navigate(PrivacyRoute) }) }
        composable<DashboardRoute> {
            DashboardScreen(
                onBack = back,
                onOpenPrivacy = { navController.navigate(PrivacyRoute) },
                // Everything was wiped: go back to the start ("Who is playing?").
                onAllDeleted = { navController.popBackStack(HomeRoute, inclusive = false) },
            )
        }
        composable<PrivacyRoute> { PrivacyScreen(onBack = back) }
    }
}
