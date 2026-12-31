package com.sparklab.engine.game

import com.sparklab.engine.chem.validateReactionMission
import com.sparklab.engine.chem.validateTargetMolecule
import com.sparklab.engine.chem.validateSceneMolecules
import com.sparklab.engine.content.ContentBundle
import com.sparklab.engine.model.Mission
import com.sparklab.engine.model.MissionObjectiveType
import com.sparklab.engine.model.SceneState
import com.sparklab.engine.model.SuccessCondition

/**
 * A localizable check message. The UI maps each case to a string resource
 * (named after the web's i18n key) or shows engine/content text.
 */
sealed interface CheckMessage {
    /** `explanation_*` keys in strings.json, joined with spaces; [fallback] if none resolve. */
    data class ContentExplanations(val keys: List<String>, val fallback: CheckMessage) : CheckMessage

    /** English text from the engine validators (molecule/reaction explanations), as on the web. */
    data class EngineText(val text: String) : CheckMessage

    /** R.string.game_great_job */
    data object GreatJob : CheckMessage

    /** R.string.game_build_atom_success / game_build_atom_fail */
    data object BuildAtomSuccess : CheckMessage
    data object BuildAtomFail : CheckMessage

    /** R.string.game_count_atoms_success / game_count_atoms_fail(have, element, target) */
    data object CountAtomsSuccess : CheckMessage
    data class CountAtomsFail(val element: String, val have: Int, val target: Int) : CheckMessage

    /** R.string.game_wrong_molecule(built, target): a known molecule, but not the mission's target. */
    data class WrongMolecule(val builtMoleculeId: String, val targetMoleculeId: String) : CheckMessage

    /** R.string.game_reaction_not_found */
    data object ReactionNotFound : CheckMessage

    /** Advanced missions (R.string.android_parts_*): nothing built, several pieces, other atoms, or the same atoms joined differently. */
    data object PartsEmpty : CheckMessage
    data class PartsSeparate(val pieces: Int) : CheckMessage
    data class PartsFormula(val yours: String, val target: String) : CheckMessage
    data class PartsHydrogens(val yours: String, val target: String) : CheckMessage
    data class PartsIsomer(val targetMoleculeId: String) : CheckMessage

    /** R.string.game_checking (objective types with no checker yet) */
    data object NotCheckable : CheckMessage
}

data class MissionCheckResult(
    val passed: Boolean,
    val message: CheckMessage,
    /** Molecules matched in the scene (build-molecule missions). */
    val matchedMoleculeIds: List<String> = emptyList(),
)

/**
 * The "Check" button. Port of `checkMission` in the web's
 * src/app/game/page.tsx, which dispatches on the objective type to the
 * engine validators. On failure the caller should also record an attempt
 * via [analyzeAttempt] (the web does this in `recordFailure`).
 *
 * Single-target build-molecule missions require the mission's TARGET
 * molecule, not just any known molecule (same as the web's
 * validateTargetMolecule, fixed on both platforms 2026-12-05).
 */
object MissionValidator {

    /**
     * [reactionCenterX] is the scene-x midline used for reaction atoms
     * without a stamped side. The Android scene is centred on x = 0, hence
     * the default (the web passes half the canvas width).
     */
    fun check(mission: Mission, scene: SceneState, content: ContentBundle, reactionCenterX: Float = 0f): MissionCheckResult =
        when (mission.objectiveType) {
            MissionObjectiveType.BUILD_MOLECULE -> if (mission.parts != null) checkParts(mission, scene, content) else checkBuildMolecule(mission, scene, content)
            MissionObjectiveType.BUILD_ATOM -> checkBuildAtom(mission, scene)
            MissionObjectiveType.COUNT_ATOMS -> checkCountAtoms(mission, scene)
            MissionObjectiveType.RUN_REACTION -> checkReaction(mission, scene, content, reactionCenterX)
            else -> MissionCheckResult(false, CheckMessage.NotCheckable)
        }

    /** What a win says, without needing the scene: used to show old notebook entries in the current language. */
    fun successMessage(mission: Mission): CheckMessage? = when (mission.objectiveType) {
        MissionObjectiveType.BUILD_MOLECULE -> CheckMessage.ContentExplanations(requiredMolecules(mission).map { "explanation_$it" }, CheckMessage.GreatJob)
        MissionObjectiveType.BUILD_ATOM -> CheckMessage.BuildAtomSuccess
        MissionObjectiveType.COUNT_ATOMS -> CheckMessage.CountAtomsSuccess
        MissionObjectiveType.RUN_REACTION -> mission.successConditions.filterIsInstance<SuccessCondition.RunReaction>().firstOrNull()
            ?.let { CheckMessage.ContentExplanations(listOf("explanation_${it.targetReactionId}"), CheckMessage.GreatJob) }
        MissionObjectiveType.SORT_CLASSIFY -> CheckMessage.ContentExplanations(listOf("explanation_${mission.missionId}"), CheckMessage.GreatJob)
        else -> null
    }

    /** Molecules a sorting mission's [answers] (molecule id to bin number) put in the wrong group. */
    fun misplaced(mission: Mission, answers: Map<String, Int>): Set<String> =
        answers.filter { (id, bin) -> id !in mission.bins[bin].moleculeIds }.keys

    /** Required molecule ids from the success conditions (falls back to allowedMolecules[0]). */
    fun requiredMolecules(mission: Mission): List<String> =
        mission.successConditions.filterIsInstance<SuccessCondition.BuildMolecule>().map { it.targetMoleculeId }
            .ifEmpty { listOfNotNull(mission.allowedMolecules.firstOrNull()) }

    private fun checkParts(mission: Mission, scene: SceneState, content: ContentBundle): MissionCheckResult {
        val target = requiredMolecules(mission).firstOrNull()?.let(content::moleculeById)
            ?: return MissionCheckResult(false, CheckMessage.NotCheckable)
        return when (val result = PartsBuilder.check(scene, target)) {
            PartsBuilder.Check.Correct -> MissionCheckResult(true, successMessage(mission)!!, listOf(target.moleculeId))
            PartsBuilder.Check.Empty -> MissionCheckResult(false, CheckMessage.PartsEmpty)
            is PartsBuilder.Check.Separate -> MissionCheckResult(false, CheckMessage.PartsSeparate(result.pieces))
            is PartsBuilder.Check.WrongFormula -> MissionCheckResult(false, CheckMessage.PartsFormula(result.yours, result.target))
            is PartsBuilder.Check.WrongHydrogens -> MissionCheckResult(false, CheckMessage.PartsHydrogens(result.yours, result.target))
            PartsBuilder.Check.Isomer -> MissionCheckResult(false, CheckMessage.PartsIsomer(target.moleculeId))
        }
    }

    private fun checkBuildMolecule(mission: Mission, scene: SceneState, content: ContentBundle): MissionCheckResult {
        val required = requiredMolecules(mission)

        if (required.size > 1) {
            val result = validateSceneMolecules(content.molecules, required, scene.atoms, scene.bonds)
            return if (result.matches) {
                MissionCheckResult(
                    true,
                    CheckMessage.ContentExplanations(required.map { "explanation_$it" }, CheckMessage.GreatJob),
                    result.matchedMoleculeIds,
                )
            } else {
                MissionCheckResult(false, CheckMessage.EngineText(result.explanation), result.matchedMoleculeIds)
            }
        }

        val target = required.firstOrNull()
        val result = validateTargetMolecule(content.molecules, target, scene.atoms, scene.bonds)
        return when {
            result.wrongMoleculeId != null && target != null -> MissionCheckResult(
                false,
                CheckMessage.WrongMolecule(result.wrongMoleculeId, target),
                listOf(result.wrongMoleculeId),
            )
            !result.matches -> MissionCheckResult(false, CheckMessage.EngineText(result.explanation))
            else -> MissionCheckResult(
                true,
                if (target != null) CheckMessage.ContentExplanations(listOf("explanation_$target"), CheckMessage.GreatJob)
                else CheckMessage.GreatJob,
                listOfNotNull(result.matchedMoleculeId),
            )
        }
    }

    private fun checkBuildAtom(mission: Mission, scene: SceneState): MissionCheckResult {
        val cond = mission.successConditions.firstOrNull() as? SuccessCondition.BuildAtom
            ?: return MissionCheckResult(false, CheckMessage.NotCheckable)
        // Same rule as the web: at least one atom of the target element (charge isn't checked).
        val passed = scene.atoms.any { it.elementId == cond.targetElement }
        return MissionCheckResult(passed, if (passed) CheckMessage.BuildAtomSuccess else CheckMessage.BuildAtomFail)
    }

    private fun checkCountAtoms(mission: Mission, scene: SceneState): MissionCheckResult {
        val counts = scene.atoms.groupingBy { it.elementId }.eachCount()
        val wrong = mission.successConditions.filterIsInstance<SuccessCondition.CountAtoms>()
            .firstOrNull { (counts[it.element] ?: 0) != it.count }
            ?: return MissionCheckResult(true, CheckMessage.CountAtomsSuccess)
        return MissionCheckResult(false, CheckMessage.CountAtomsFail(wrong.element, counts[wrong.element] ?: 0, wrong.count))
    }

    private fun checkReaction(mission: Mission, scene: SceneState, content: ContentBundle, centerX: Float): MissionCheckResult {
        val cond = mission.successConditions.firstOrNull() as? SuccessCondition.RunReaction
            ?: return MissionCheckResult(false, CheckMessage.NotCheckable)
        val reaction = content.reactionById(cond.targetReactionId)
            ?: return MissionCheckResult(false, CheckMessage.ReactionNotFound)
        val result = validateReactionMission(reaction, content.molecules, scene.atoms, scene.bonds, centerX)
        return if (result.success) {
            MissionCheckResult(
                true,
                CheckMessage.ContentExplanations(listOf("explanation_${reaction.reactionId}"), CheckMessage.EngineText(result.explanation)),
            )
        } else {
            MissionCheckResult(false, CheckMessage.EngineText(result.explanation))
        }
    }
}

/**
 * Resolves `explanation_*` keys from strings.json, skipping missing ones
 * (the web's getString would show the raw key). Null if none resolve.
 */
fun ContentBundle.explanationText(keys: List<String>, locale: String = "en"): String? =
    keys.map { string(it, locale) }.filter { !it.startsWith("explanation_") && it.isNotBlank() }
        .takeIf { it.isNotEmpty() }?.joinToString(" ")
