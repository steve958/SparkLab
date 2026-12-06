package com.sparklab.engine.game

import com.sparklab.engine.model.MasteryCheckResult
import com.sparklab.engine.model.MasteryPhase
import com.sparklab.engine.model.Mission
import com.sparklab.engine.model.MissionObjectiveType
import com.sparklab.engine.model.MissionProgress
import com.sparklab.engine.model.World

/**
 * Progress rules from the web's progressStore.isMissionUnlocked and
 * game/page.tsx finalizeMission, kept pure so the ViewModels and tests share them.
 */
object Progression {

    /** Unlocked when every prerequisite has at least one star. */
    fun isMissionUnlocked(mission: Mission, progress: List<MissionProgress>): Boolean =
        mission.prerequisites.all { pre -> progress.any { it.missionId == pre && it.stars >= 1 } }

    /**
     * New progress record after a successful run. A replay never demotes:
     * it keeps the best stars and best independence, adds the run's
     * attempts, and keeps the first-clear timestamp.
     */
    fun mergeCompletion(
        previous: MissionProgress?,
        profileId: String,
        missionId: String,
        score: ScoreCalculation,
        attemptsThisRun: Int,
        now: Long = System.currentTimeMillis(),
    ): MissionProgress = MissionProgress(
        profileId = profileId,
        missionId = missionId,
        stars = maxOf(previous?.stars ?: 0, score.stars),
        completedAt = previous?.completedAt ?: now,
        attempts = (previous?.attempts ?: 0) + attemptsThisRun,
        bestIndependenceScore = maxOf(previous?.bestIndependenceScore ?: 0.0, score.independenceScore),
    )

    /** The molecule credited for "first molecule" badges: the target of a build-molecule mission. */
    fun badgeMoleculeFor(mission: Mission): String? =
        if (mission.objectiveType == MissionObjectiveType.BUILD_MOLECULE) mission.allowedMolecules.firstOrNull() else null

    // --- World map / mission browser (web WorldMap.statsFor, MissionBrowser) ---

    data class WorldStats(
        val worldId: String,
        val total: Int,
        val completed: Int,
        val totalStars: Int,
        val maxStars: Int,
    ) {
        val isStarted get() = completed > 0
        /** Every mission cleared with at least one star. */
        val isMastered get() = total > 0 && completed == total
    }

    /** Missions of a world in content order (the web filters content.missions, not world.missionIds). */
    fun worldMissions(worldId: String, missions: List<Mission>) = missions.filter { it.worldId == worldId }

    fun worldStats(world: World, missions: List<Mission>, progress: List<MissionProgress>): WorldStats {
        val ids = worldMissions(world.worldId, missions).map { it.missionId }.toSet()
        val wp = progress.filter { it.missionId in ids }
        return WorldStats(world.worldId, ids.size, wp.count { it.stars > 0 }, wp.sumOf { it.stars }, ids.size * 3)
    }

    /** Index of the first world that isn't mastered (the map's "next up" call-out), or -1. */
    fun nextUpWorldIndex(stats: List<WorldStats>) = stats.indexOfFirst { !it.isMastered }

    /** First unlocked mission without stars in the world (the browser's "Next up" badge). */
    fun nextUpMission(worldMissions: List<Mission>, progress: List<MissionProgress>): Mission? =
        worldMissions.firstOrNull { m ->
            isMissionUnlocked(m, progress) && (progress.firstOrNull { it.missionId == m.missionId }?.stars ?: 0) == 0
        }

    /** Which mastery-check state the browser shows for a world (web MissionBrowser). */
    sealed interface MasteryStatus {
        /** Pre-check available. [started] = the player already has stars here (changes the copy). */
        data class PreAvailable(val started: Boolean) : MasteryStatus
        data class PreDone(val pre: MasteryCheckResult) : MasteryStatus
        data class PostAvailable(val pre: MasteryCheckResult?) : MasteryStatus
        data class PostDone(val pre: MasteryCheckResult?, val post: MasteryCheckResult) : MasteryStatus
    }

    fun masteryStatus(worldId: String, stats: WorldStats, results: List<MasteryCheckResult>): MasteryStatus {
        val pre = results.firstOrNull { it.worldId == worldId && it.phase == MasteryPhase.PRE }
        val post = results.firstOrNull { it.worldId == worldId && it.phase == MasteryPhase.POST }
        return when {
            !stats.isMastered && pre == null -> MasteryStatus.PreAvailable(started = stats.completed > 0)
            !stats.isMastered -> MasteryStatus.PreDone(pre!!)
            post == null -> MasteryStatus.PostAvailable(pre)
            else -> MasteryStatus.PostDone(pre, post)
        }
    }
}
