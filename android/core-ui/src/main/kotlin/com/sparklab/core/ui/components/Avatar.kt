package com.sparklab.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Adjust
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Biotech
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sparklab.core.ui.theme.parseHexColor

/**
 * Avatar palette and accessories. Port of the web's components/AvatarBadge.tsx.
 * The stored values (hex colour, accessory key) are shared with the web,
 * so keep the keys identical; only the icons differ (Lucide → Material).
 */
object Avatar {
    val PALETTE = listOf("#15803d", "#3b82f6", "#8b5cf6", "#ec4899", "#f97316", "#eab308", "#0ea5e9", "#64748b")

    /** Web accessory key → closest Material icon. Order matches the web builder. */
    val ACCESSORIES: List<Pair<String, ImageVector>> = listOf(
        "sparkles" to Icons.Filled.AutoAwesome,
        "atom" to Icons.Filled.Adjust,
        "flask" to Icons.Filled.Science,
        "flaskRound" to Icons.Outlined.Science,
        "microscope" to Icons.Filled.Biotech,
        "lightbulb" to Icons.Filled.Lightbulb,
        "star" to Icons.Filled.Star,
        "wand" to Icons.Filled.AutoFixHigh,
    )

    const val DEFAULT_COLOR = "#15803d"
    const val DEFAULT_ACCESSORY = "sparkles"

    fun iconFor(key: String?): ImageVector = ACCESSORIES.firstOrNull { it.first == key }?.second ?: Icons.Filled.AutoAwesome
}

/**
 * Coloured circle with the name's initial and a small accessory badge.
 * Decorative (hidden from TalkBack), like the web's aria-hidden badge.
 */
@Composable
fun AvatarBadge(name: String, color: String?, accessory: String?, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val bg = parseHexColor(color ?: Avatar.DEFAULT_COLOR) ?: Color(0xFF15803D)
    val badge = size * 0.36f
    Box(modifier.size(size).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Box(Modifier.size(size).background(bg, CircleShape), contentAlignment = Alignment.Center) {
            Text(
                name.trim().firstOrNull()?.uppercase() ?: "?",
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = (size.value * 0.42f).sp,
            )
        }
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .offset(x = size * 0.04f, y = size * 0.04f)
                .size(badge)
                .background(Color.White, CircleShape)
                .border(1.5.dp, bg, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Avatar.iconFor(accessory), contentDescription = null, tint = bg, modifier = Modifier.size(badge * 0.66f))
        }
    }
}
