package com.sparklab.feature.game

import androidx.compose.runtime.Composable
import com.sparklab.engine.content.ContentLocalizer

/**
 * Free play with every element. Port of the web's src/app/sandbox/page.tsx,
 * which (like this) reuses the mission screen with a synthetic "sandbox"
 * mission. "Save creation" writes a notebook entry when the bench is a
 * known molecule.
 *
 * Android difference: the toolbar keeps Undo/Redo/Delete as in missions
 * (the web sandbox shows only Clear; its delete is long-press only, which
 * also works here).
 */
@Composable
fun SandboxScreen(localizer: ContentLocalizer, onBack: () -> Unit) =
    GameScreen(missionId = "sandbox", localizer = localizer, onBack = onBack, onNextMission = {}, sandbox = true)
