package com.sparklab.feature.game

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import com.sparklab.core.ui.theme.LocalReducedMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Burst of element-coloured "atoms" when a mission is won: port of
 * components/MissionCompleteConfetti.tsx and its `mission-burst` CSS
 * keyframes. 28 particles fly out 110–240 dp from the centre with the same
 * delays, durations, scale and opacity curve. Draws nothing with reduced
 * motion, like the web. Drawn over the completion card; decorative only
 * (no semantics, no input).
 */
@Composable
fun MissionConfetti(modifier: Modifier = Modifier) {
    if (LocalReducedMotion.current) return
    val particles = remember { makeParticles(PARTICLE_COUNT) }
    val clock = remember { Animatable(0f) }
    LaunchedEffect(Unit) { clock.animateTo(TOTAL_MS, tween(TOTAL_MS.toInt(), easing = LinearEasing)) }
    val density = LocalDensity.current.density

    Canvas(modifier) {
        val t = clock.value
        val c = Offset(size.width / 2f, size.height / 2f)
        for (p in particles) {
            val f = burstFrame((t - p.delayMs) / p.durationMs)
            if (f.alpha <= 0f) continue
            val center = c + Offset(p.dx * f.travel, p.dy * f.travel) * density
            val radius = p.sizeDp / 2f * f.scale * density
            // The web's box-shadow glow (0 0 8px colour/aa), approximated with a soft halo.
            drawCircle(p.color, radius + 4f * density, center, alpha = 0.25f * f.alpha)
            drawCircle(p.color, radius, center, alpha = f.alpha)
        }
    }
}

internal data class BurstParticle(val color: Color, val dx: Float, val dy: Float, val sizeDp: Float, val delayMs: Float, val durationMs: Float)

/** Opacity, scale and fraction of the travel distance at one moment of the burst. */
internal data class BurstFrame(val alpha: Float, val scale: Float, val travel: Float)

private val EASE = CubicBezierEasing(0.2f, 0.7f, 0.4f, 1f)

/**
 * The `mission-burst` keyframes at progress [p] (0..1; below 0 is the delay):
 * 0% invisible at the centre, scale 0.2; 18% fully visible at 40% of the
 * way, scale 1.05; 100% faded out at the end, scale 0.6. CSS eases each
 * keyframe segment separately, and fill-mode both holds the end states.
 */
internal fun burstFrame(p: Float): BurstFrame {
    if (p <= 0f) return BurstFrame(0f, 0.2f, 0f)
    if (p >= 1f) return BurstFrame(0f, 0.6f, 1f)
    return if (p < 0.18f) {
        val e = EASE.transform(p / 0.18f)
        BurstFrame(e, 0.2f + (1.05f - 0.2f) * e, 0.4f * e)
    } else {
        val e = EASE.transform((p - 0.18f) / 0.82f)
        BurstFrame(1f - e, 1.05f + (0.6f - 1.05f) * e, 0.4f + 0.6f * e)
    }
}

/** Same colours and random ranges as the web's makeParticles. */
private val PARTICLE_COLORS = listOf(
    0xFFEF4444, 0xFF3B82F6, 0xFF475569, 0xFFF59E0B, 0xFF84CC16, 0xFF06B6D4, 0xFF8B5CF6, 0xFF15803D,
).map { Color(it) }

internal fun makeParticles(count: Int, random: Random = Random.Default): List<BurstParticle> = List(count) { i ->
    val angle = i.toFloat() / count * 2 * PI.toFloat() + (random.nextFloat() - 0.5f) * 0.5f
    val distance = 110f + random.nextFloat() * 130f
    BurstParticle(
        color = PARTICLE_COLORS[i % PARTICLE_COLORS.size],
        dx = cos(angle) * distance,
        dy = sin(angle) * distance,
        sizeDp = 7f + random.nextFloat() * 8f,
        delayMs = random.nextFloat() * 120f,
        durationMs = 950f + random.nextFloat() * 350f,
    )
}

private const val PARTICLE_COUNT = 28

/** Longest delay + longest duration: the burst is over after this. */
private const val TOTAL_MS = 120f + 1300f
