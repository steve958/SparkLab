package com.sparklab.engine.game

import com.sparklab.engine.model.BadgeAward
import com.sparklab.engine.model.BadgeDefinition
import com.sparklab.engine.model.BadgeTrigger
import com.sparklab.engine.model.Discovery
import com.sparklab.engine.model.Mission
import com.sparklab.engine.model.MissionProgress
import com.sparklab.engine.model.SuccessCondition

/** Port of src/engine/badges.ts. */
data class BadgeEvalContext(
    /** The mission just completed, or null when the trigger isn't mission-related. */
    val justCompleted: Mission?,
    val starsEarned: Int,
    val hintsUsed: Int,
    val matchedMoleculeId: String?,
    /** All progress for the profile, INCLUDING the just-completed mission. */
    val allProgress: List<MissionProgress>,
    val allMissions: List<Mission>,
    val allDiscoveries: List<Discovery>,
    val alreadyEarned: List<BadgeAward>,
)

/** Badges newly earned after an event. Pure; the caller persists them. */
fun evaluateBadges(defs: List<BadgeDefinition>, ctx: BadgeEvalContext): List<BadgeDefinition> {
    val earned = ctx.alreadyEarned.mapTo(HashSet()) { it.badgeId }
    return defs.filter { it.badgeId !in earned && triggerSatisfied(it.trigger, ctx) }
}

private fun triggerSatisfied(trigger: BadgeTrigger, ctx: BadgeEvalContext): Boolean {
    val completedCount = ctx.allProgress.count { it.stars > 0 }
    return when (trigger) {
        BadgeTrigger.FirstMissionComplete -> completedCount == 1 && ctx.justCompleted != null

        is BadgeTrigger.FirstMolecule -> ctx.matchedMoleculeId == trigger.moleculeId

        is BadgeTrigger.CompleteWorld -> {
            val worldMissions = ctx.allMissions.filter { it.worldId == trigger.worldId }
            worldMissions.isNotEmpty() && worldMissions.all { m ->
                ctx.allProgress.any { it.missionId == m.missionId && it.stars > 0 }
            }
        }

        is BadgeTrigger.NoHintClear -> {
            val done = ctx.justCompleted
            done != null && ctx.starsEarned > 0 &&
                (trigger.missionId == null || done.missionId == trigger.missionId) &&
                ctx.hintsUsed == 0
        }

        is BadgeTrigger.PerfectMission -> {
            val done = ctx.justCompleted
            done != null && ctx.starsEarned >= 3 &&
                (trigger.missionId == null || done.missionId == trigger.missionId)
        }

        is BadgeTrigger.MissionCount -> completedCount >= trigger.count

        is BadgeTrigger.ElementsDiscovered -> {
            // Approximated from completed missions' target elements + allowed elements (as on the web).
            val elements = HashSet<String>()
            for (p in ctx.allProgress) {
                if (p.stars <= 0) continue
                val m = ctx.allMissions.firstOrNull { it.missionId == p.missionId } ?: continue
                for (c in m.successConditions) {
                    when (c) {
                        is SuccessCondition.BuildAtom -> elements += c.targetElement
                        is SuccessCondition.CountAtoms -> elements += c.element
                        else -> Unit
                    }
                }
                elements += m.allowedElements
            }
            elements.size >= trigger.count
        }
    }
}
