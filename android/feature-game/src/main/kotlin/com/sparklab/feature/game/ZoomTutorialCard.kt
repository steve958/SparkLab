package com.sparklab.feature.game

import android.content.res.Configuration
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sparklab.core.ui.R
import com.sparklab.core.ui.theme.LocalReducedMotion

/**
 * Corner card that loops a tiny "zooming in reveals the inside of the atom"
 * demo: port of components/ZoomTutorialCoachmark.tsx. The caller shows it
 * until the player taps ✕ or zooms past 1.4× (both remembered for the whole
 * device, like the web's localStorage key).
 *
 * Text says "pinch" on touch screens and "scroll" without one (Chromebooks
 * with a mouse), like the web's touch check.
 */
@Composable
fun ZoomTutorialCard(onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val touch = LocalConfiguration.current.touchscreen != Configuration.TOUCHSCREEN_NOTOUCH
    val region = stringResource(R.string.onboarding_zoom_region_aria)
    Surface(
        color = Color.White.copy(alpha = 0.95f),
        contentColor = Color(0xFF1E293B),
        shape = RoundedCornerShape(12.dp),
        shadowElevation = 6.dp,
        modifier = modifier.widthIn(max = 240.dp).border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(12.dp)).semantics { paneTitle = region },
    ) {
        Row(Modifier.padding(start = 10.dp, top = 8.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ZoomDemo(Modifier.size(56.dp))
            Column(Modifier.weight(1f).align(Alignment.CenterVertically)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                    Text(stringResource(R.string.onboarding_zoom_title), fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp))
                }
                Text(
                    stringResource(if (touch) R.string.onboarding_zoom_pinch else R.string.onboarding_zoom_scroll),
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    color = Color(0xFF475569),
                )
            }
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.Top)) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.onboarding_zoom_dismiss), tint = Color(0xFF94A3B8), modifier = Modifier.size(16.dp))
            }
        }
    }
}

/**
 * The looping atom (web ZoomDemoSvg + the zoom-tutorial-* keyframes): the
 * body pulses to 1.08× over 4 s while the shell, nucleus and an orbiting
 * electron fade in and out. Reduced motion shows the static frame with the
 * detail visible, as the web does when its animations are switched off.
 */
@Composable
private fun ZoomDemo(modifier: Modifier) {
    val reduced = LocalReducedMotion.current
    val transition = rememberInfiniteTransition(label = "zoomDemo")
    val pulse by transition.animateFloat(
        1f, 1.08f, infiniteRepeatable(tween(2000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse",
    )
    val detail by transition.animateFloat(
        0f, 0f,
        infiniteRepeatable(
            keyframes {
                durationMillis = 4000
                0f at 0; 0f at 800; 1f at 1400; 1f at 2600; 0f at 3200; 0f at 4000
            },
        ),
        label = "detail",
    )
    val orbit by transition.animateFloat(0f, 360f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "orbit")
    val textMeasurer = rememberTextMeasurer()

    Box(modifier.background(Color(0xFFF0F9FF), RoundedCornerShape(8.dp)).border(1.dp, Color(0xFFE0F2FE), RoundedCornerShape(8.dp))) {
        Canvas(Modifier.size(56.dp)) {
            // Work in the web's 60×60 viewBox.
            val u = size.minDimension / 60f
            val c = Offset(size.width / 2f, size.height / 2f)
            scale(if (reduced) 1f else pulse, c) {
                drawCircle(
                    Brush.radialGradient(
                        0f to Color(0xFF7DD3FC), 0.6f to Color(0xFF3B82F6), 1f to Color(0xFF1E40AF),
                        center = c + Offset(-6f * u, -10.8f * u), radius = 26f * u,
                    ),
                    20f * u, c,
                )
                drawCircle(Color(0x400F172A), 20f * u, c, style = Stroke(0.7f * u))
                val label = textMeasurer.measure("O", TextStyle(color = Color.White, fontSize = (13f * u).toSp(), fontWeight = FontWeight.Bold))
                drawText(label, topLeft = c + Offset(-label.size.width / 2f, -label.size.height / 2f + 2f * u))

                val a = if (reduced) 1f else detail
                if (a > 0f) {
                    drawCircle(Color(0xFF64748B).copy(alpha = 0.7f * a), 14f * u, c, style = Stroke(0.6f * u))
                    drawCircle(Color(0xFFEF4444).copy(alpha = a), 1.6f * u, c + Offset(-1.5f * u, 0f))
                    drawCircle(Color(0xFFEF4444).copy(alpha = a), 1.6f * u, c + Offset(1.5f * u, 0f))
                    drawCircle(Color(0xFF94A3B8).copy(alpha = a), 1.6f * u, c + Offset(0f, 2f * u))
                    rotate(if (reduced) 0f else orbit, c) {
                        val e = c + Offset(0f, -14f * u)
                        drawCircle(Color.White.copy(alpha = a), 1.6f * u, e)
                        drawCircle(Color(0xFF334155).copy(alpha = a), 1.6f * u, e, style = Stroke(0.4f * u))
                    }
                }
            }
        }
    }
}
