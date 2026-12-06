package com.sparklab.engine.game

import com.sparklab.engine.model.ScoreState
import kotlin.math.max

/** Port of src/engine/scoring.ts. */
data class ScoreCalculation(
    val stars: Int,
    val correctness: Boolean,
    val independenceScore: Double,
    val explanationCorrect: Boolean?,
)

fun calculateScore(
    missionCorrect: Boolean,
    hintsUsed: Int,
    explanationCorrect: Boolean?,
    attempts: Int,
): ScoreCalculation {
    // Independence: 1.0 = no hints, 0.5 = 1 hint, 0.25 = 2 hints, 0.0 = 3+.
    val independence = when (hintsUsed) {
        0 -> 1.0
        1 -> 0.5
        2 -> 0.25
        else -> 0.0
    }

    // 0 = incorrect; 1 = correct with hints; 2 = no hints OR correct
    // explanation; 3 = no hints AND correct explanation.
    var stars = 0
    if (missionCorrect) {
        stars = 1
        if (hintsUsed == 0 || explanationCorrect == true) stars = 2
        if (hintsUsed == 0 && explanationCorrect == true) stars = 3
    }

    // Soft penalty for many attempts.
    if (attempts > 3 && stars > 1) stars = max(1, stars - 1)

    return ScoreCalculation(stars, missionCorrect, independence, explanationCorrect)
}

fun createInitialScoreState(now: Long = System.currentTimeMillis()): ScoreState = ScoreState(startTime = now)
