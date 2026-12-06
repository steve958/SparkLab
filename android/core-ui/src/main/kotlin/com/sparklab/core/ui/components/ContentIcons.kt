package com.sparklab.core.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Adjust
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.outlined.Science
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Content JSON names icons by their Lucide name (the web renders them with
 * lucide-react, e.g. badges.json `"icon": "Flame"`). This maps them to the
 * closest Material icon. Unknown names fall back to AutoAwesome (the web
 * falls back to Sparkles), so a typo in content never crashes.
 */
object ContentIcons {
    private val LUCIDE = mapOf(
        "Atom" to Icons.Filled.Adjust,
        "Award" to Icons.Filled.MilitaryTech,
        "Diamond" to Icons.Filled.Diamond,
        "Droplets" to Icons.Filled.WaterDrop,
        "Flame" to Icons.Filled.LocalFireDepartment,
        "FlaskConical" to Icons.Filled.Science,
        "FlaskRound" to Icons.Outlined.Science,
        "Lightbulb" to Icons.Filled.Lightbulb,
        "Sparkles" to Icons.Filled.AutoAwesome,
        "Star" to Icons.Filled.Star,
        "TrendingUp" to Icons.AutoMirrored.Filled.TrendingUp,
        "Wind" to Icons.Filled.Air,
    )

    fun lucide(name: String): ImageVector = LUCIDE[name] ?: Icons.Filled.AutoAwesome

    /** True when [name] has an explicit mapping (used by the content test of icon coverage). */
    fun isMapped(name: String) = name in LUCIDE
}
