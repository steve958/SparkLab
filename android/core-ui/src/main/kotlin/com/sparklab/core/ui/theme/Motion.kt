package com.sparklab.core.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * The current player's "Reduced Motion" setting (web PlayerSettings.reducedMotion).
 * Provided at the app root. Screens skip decorative animation (shake, pulses,
 * confetti) when true. The system "Remove animations" switch is honoured by
 * Compose on its own.
 */
val LocalReducedMotion = staticCompositionLocalOf { false }
