package com.sparklab.engine.game

import com.sparklab.engine.chem.GraphMatcher
import com.sparklab.engine.chem.bondOrderOf
import com.sparklab.engine.chem.validateReactionMission
import com.sparklab.engine.chem.validateSceneMolecules
import com.sparklab.engine.chem.validateTargetMolecule
import com.sparklab.engine.model.AttemptOutcome
import com.sparklab.engine.model.AttemptRecord
import com.sparklab.engine.model.Element
import com.sparklab.engine.model.HintAction
import com.sparklab.engine.model.HintSet
import com.sparklab.engine.model.Mission
import com.sparklab.engine.model.MissionObjectiveType
import com.sparklab.engine.model.Molecule
import com.sparklab.engine.model.Reaction
import com.sparklab.engine.model.SceneAtom
import com.sparklab.engine.model.SceneBond
import com.sparklab.engine.model.SuccessCondition
import kotlinx.serialization.json.JsonElement

/**
 * Port of src/engine/hints.ts.
 *
 * Hint text is English on both platforms: the web HUD shows
 * `generateAdaptiveHint(...).text` directly. Localizing it means switching
 * both engines to string keys + arguments; do that on both sides together.
 */
data class HintResult(
    val tier: Int,
    val text: String,
    val action: HintAction,
    /** Atoms to highlight (the web's array-valued actionPayload). */
    val highlightAtomIds: List<String> = emptyList(),
    /** Authored tier payload (generateHint only). */
    val payload: JsonElement? = null,
)

/** Static tiered hints with two scene-aware overrides. Not used by the web UI (it uses the adaptive hints). */
fun generateHint(
    mission: Mission,
    atoms: List<SceneAtom>,
    bonds: List<SceneBond>,
    hintSet: HintSet,
    hintsUsed: Int,
): HintResult {
    val tier = minOf(hintsUsed, hintSet.tiers.size - 1)
    val tierData = hintSet.tiers.getOrNull(tier)
        ?: return HintResult(0, "Think about what atoms you need and how they connect.", HintAction.EXPLAIN_CONCEPT)

    if (mission.objectiveType == MissionObjectiveType.BUILD_MOLECULE && atoms.isNotEmpty() &&
        mission.allowedMolecules.firstOrNull() != null
    ) {
        val unbonded = findUnbondedAtoms(atoms, bonds)
        if (unbonded.isNotEmpty() && tier == 0) {
            return HintResult(0, "Some atoms are not connected yet. Try bonding them together.", HintAction.HIGHLIGHT_ATOMS, unbonded)
        }
        val incomplete = findIncompleteValence(atoms, bonds)
        if (incomplete.isNotEmpty() && tier == 1) {
            return HintResult(1, tierData.textKey, HintAction.HIGHLIGHT_ATOMS, incomplete)
        }
    }
    return HintResult(tier, tierData.textKey, tierData.action, payload = tierData.actionPayload)
}

internal fun findUnbondedAtoms(atoms: List<SceneAtom>, bonds: List<SceneBond>): List<String> {
    val bonded = HashSet<String>()
    bonds.forEach { bonded += it.atomAId; bonded += it.atomBId }
    return atoms.filter { it.id !in bonded }.map { it.id }
}

/** Hard-coded "typical" bond counts, the same simplified table as the web. */
private val EXPECTED_BONDS = mapOf("H" to 1, "O" to 2, "C" to 4, "N" to 3, "Cl" to 1, "Na" to 1)

internal fun findIncompleteValence(atoms: List<SceneAtom>, bonds: List<SceneBond>): List<String> =
    atoms.filter { atom ->
        val expected = EXPECTED_BONDS[atom.elementId] ?: 0
        expected > 0 && bondOrderOf(atom.id, bonds) < expected
    }.map { it.id }

// ============================================================================
// Adaptive hints v1.5: diagnosis from the scene + escalation from history.
// ============================================================================

data class AnalysisContext(
    val mission: Mission,
    val atoms: List<SceneAtom>,
    val bonds: List<SceneBond>,
    val molecules: List<Molecule>,
    val elements: List<Element>,
    /** Needed to recognise a finished reaction; without it, reactions are never reported as solved. */
    val reactions: List<Reaction> = emptyList(),
)

data class AttemptAnalysis(
    val outcome: AttemptOutcome,
    /** Machine-readable detail, e.g. "O:1" (missing) or "H:1/2" (have/want). */
    val detail: String? = null,
    val highlightAtomIds: List<String> = emptyList(),
)

/** The atoms of the bonded groups that already are one of the mission's molecules. */
private fun finishedAtomIds(ctx: AnalysisContext, required: List<String>): Set<String> {
    val left = required.toMutableList()
    return GraphMatcher.findConnectedComponents(ctx.atoms, ctx.bonds)
        .filter { ids -> GraphMatcher.matchComponentToMolecule(ids, ctx.atoms, ctx.bonds, ctx.molecules)?.let(left::remove) == true }
        .flatten().toSet()
}

/** Several molecules to build (Ionic vs Covalent, Salt Water): hints then talk about the mission, not one of them. */
private fun Mission.buildsSeveral() =
    objectiveType == MissionObjectiveType.BUILD_MOLECULE && MissionValidator.requiredMolecules(this).size > 1

/**
 * Would Check pass right now? Same rules as [MissionValidator], so a hint
 * never tells a player that a correct scene is wrong.
 */
private fun isSolved(ctx: AnalysisContext): Boolean {
    val (mission, atoms, bonds, molecules) = ctx
    return when (mission.objectiveType) {
        MissionObjectiveType.BUILD_ATOM -> {
            val cond = mission.successConditions.firstOrNull() as? SuccessCondition.BuildAtom
            cond != null && atoms.any { it.elementId == cond.targetElement }
        }
        MissionObjectiveType.COUNT_ATOMS -> {
            val wanted = mission.successConditions.filterIsInstance<SuccessCondition.CountAtoms>()
            wanted.isNotEmpty() && wanted.all { c -> atoms.count { it.elementId == c.element } == c.count }
        }
        MissionObjectiveType.BUILD_MOLECULE -> {
            val required = MissionValidator.requiredMolecules(mission)
            when (required.size) {
                0 -> false
                1 -> validateTargetMolecule(molecules, required.single(), atoms, bonds).matches
                else -> validateSceneMolecules(molecules, required, atoms, bonds).matches
            }
        }
        MissionObjectiveType.RUN_REACTION -> {
            val cond = mission.successConditions.firstOrNull() as? SuccessCondition.RunReaction
            val reaction = ctx.reactions.firstOrNull { it.reactionId == cond?.targetReactionId }
            // Without a stamped side, left and right can't be told apart: don't claim success.
            reaction != null && atoms.none { it.side == null } && validateReactionMission(reaction, molecules, atoms, bonds, 0f).success
        }
        else -> false
    }
}

/** One dominant diagnosis of the scene against the mission; OTHER is the catch-all. */
fun analyzeAttempt(ctx: AnalysisContext): AttemptAnalysis {
    val (mission, atoms, bonds, molecules) = ctx
    if (atoms.isEmpty()) return AttemptAnalysis(AttemptOutcome.NO_ATOMS)
    if (isSolved(ctx)) return AttemptAnalysis(AttemptOutcome.SUCCESS)

    return when (mission.objectiveType) {
        MissionObjectiveType.BUILD_ATOM -> {
            val cond = mission.successConditions.firstOrNull() as? SuccessCondition.BuildAtom
                ?: return AttemptAnalysis(AttemptOutcome.OTHER)
            if (atoms.none { it.elementId == cond.targetElement }) {
                AttemptAnalysis(AttemptOutcome.WRONG_ELEMENT_BUILT, cond.targetElement, atoms.map { it.id })
            } else {
                AttemptAnalysis(AttemptOutcome.OTHER)
            }
        }

        MissionObjectiveType.COUNT_ATOMS -> {
            val counts = atoms.groupingBy { it.elementId }.eachCount()
            for (cond in mission.successConditions.filterIsInstance<SuccessCondition.CountAtoms>()) {
                val have = counts[cond.element] ?: 0
                if (have != cond.count) {
                    return AttemptAnalysis(
                        AttemptOutcome.WRONG_ATOM_COUNTS,
                        "${cond.element}:$have/${cond.count}",
                        atoms.filter { it.elementId == cond.element }.map { it.id },
                    )
                }
            }
            AttemptAnalysis(AttemptOutcome.OTHER)
        }

        MissionObjectiveType.BUILD_MOLECULE -> {
            val required = MissionValidator.requiredMolecules(mission)
            val targets = required.mapNotNull { id -> molecules.firstOrNull { it.moleculeId == id } }
            if (targets.isEmpty()) return AttemptAnalysis(AttemptOutcome.OTHER)
            val sceneCounts = atoms.groupingBy { it.elementId }.eachCount()
            val targetCounts = targets.flatMap { it.allowedBondGraph.nodes }.groupingBy { it.elementId }.eachCount()

            for ((el, want) in targetCounts) {
                val have = sceneCounts[el] ?: 0
                if (have == 0) return AttemptAnalysis(AttemptOutcome.MISSING_ELEMENT, "$el:$want")
                if (have != want) {
                    return AttemptAnalysis(
                        AttemptOutcome.WRONG_ATOM_COUNTS, "$el:$have/$want",
                        atoms.filter { it.elementId == el }.map { it.id },
                    )
                }
            }
            for ((el, have) in sceneCounts) {
                if (el !in targetCounts) {
                    return AttemptAnalysis(
                        AttemptOutcome.EXTRA_ELEMENT, "$el:$have",
                        atoms.filter { it.elementId == el }.map { it.id },
                    )
                }
            }
            val unbonded = findUnbondedAtoms(atoms, bonds)
            if (unbonded.isNotEmpty()) return AttemptAnalysis(AttemptOutcome.UNBONDED_ATOMS, highlightAtomIds = unbonded)
            val incomplete = findIncompleteValence(atoms, bonds)
            if (incomplete.isNotEmpty()) return AttemptAnalysis(AttemptOutcome.INCOMPLETE_VALENCE, highlightAtomIds = incomplete)
            // With several molecules, leave the finished ones alone.
            val done = if (required.size > 1) finishedAtomIds(ctx, required) else emptySet()
            AttemptAnalysis(AttemptOutcome.WRONG_STRUCTURE, highlightAtomIds = atoms.map { it.id }.filter { it !in done })
        }

        MissionObjectiveType.RUN_REACTION -> {
            val unbonded = findUnbondedAtoms(atoms, bonds)
            if (unbonded.isNotEmpty()) AttemptAnalysis(AttemptOutcome.UNBONDED_ATOMS, highlightAtomIds = unbonded)
            else AttemptAnalysis(AttemptOutcome.UNBALANCED_REACTION)
        }

        else -> AttemptAnalysis(AttemptOutcome.OTHER)
    }
}

/**
 * Adaptive hint: diagnosis + escalation. Pressure = explicit hint clicks +
 * (repeats of the current outcome − 1). 0 → generic, 1 → specific,
 * 2+ → "show me".
 */
fun generateAdaptiveHint(ctx: AnalysisContext, hintsUsed: Int, attempts: List<AttemptRecord>): HintResult {
    val analysis = analyzeAttempt(ctx)
    val repeats = attempts.asReversed().takeWhile { it.outcome == analysis.outcome }.size
    val pressure = hintsUsed + maxOf(0, repeats - 1)
    val tier = minOf(2, pressure)
    // Nothing to show when it's already right.
    val solved = analysis.outcome == AttemptOutcome.SUCCESS
    val showMe = pressure >= 2 && !solved
    val action = when {
        showMe -> HintAction.SHOW_ME
        tier == 0 || solved -> HintAction.EXPLAIN_CONCEPT
        else -> HintAction.HIGHLIGHT_ATOMS
    }
    return HintResult(tier, hintTextFor(ctx, analysis, tier, showMe), action, analysis.highlightAtomIds)
}

private fun hintTextFor(ctx: AnalysisContext, analysis: AttemptAnalysis, tier: Int, showMe: Boolean): String {
    val targetName = ctx.molecules.firstOrNull { it.moleculeId == ctx.mission.allowedMolecules.firstOrNull() }
        ?.displayName ?: "this molecule"
    val several = ctx.mission.buildsSeveral()
    val who = if (several) "this mission" else targetName
    val detail = analysis.detail.orEmpty()

    return when (analysis.outcome) {
        AttemptOutcome.NO_ATOMS -> "Start by adding an atom from the tray below."
        AttemptOutcome.WRONG_ELEMENT_BUILT ->
            "This mission needs a ${analysis.detail ?: "different"} atom — try removing what's there and adding the right one."
        AttemptOutcome.MISSING_ELEMENT -> {
            val (el, want) = detail.split(":").let { it.getOrElse(0) { "" } to it.getOrElse(1) { "" } }
            "${if (several) "This mission" else targetName} needs $want $el atom${if (want == "1") "" else "s"} — add one to your bench."
        }
        AttemptOutcome.WRONG_ATOM_COUNTS -> {
            val parts = detail.split(":")
            val el = parts.getOrElse(0) { "" }
            val fraction = parts.getOrElse(1) { "0/0" }.split("/")
            val have = fraction.getOrElse(0) { "0" }
            val want = fraction.getOrElse(1) { "0" }
            val haveN = have.toIntOrNull() ?: 0
            val wantN = want.toIntOrNull() ?: 0
            if (haveN > wantN) {
                "You have $have $el atoms, but $who only needs $want. Try removing ${haveN - wantN}."
            } else {
                "You have $have $el atom${if (have == "1") "" else "s"}, but $who needs $want. Add ${wantN - haveN} more."
            }
        }
        AttemptOutcome.EXTRA_ELEMENT ->
            "${detail.substringBefore(":")} isn't part of $who. Try removing it and using only the elements in the tray."
        AttemptOutcome.UNBONDED_ATOMS -> when {
            showMe -> "Watch — these atoms need to connect. Click them in the order shown to bond them."
            tier >= 1 -> "Some atoms aren't connected yet. Click two atoms in a row to bond them together."
            else -> "Look for atoms that aren't linked to anything else."
        }
        AttemptOutcome.INCOMPLETE_VALENCE -> when {
            showMe -> "Watch — the highlighted atoms still need more bonds. Each element wants a specific number of connections."
            tier >= 1 -> "Some atoms still need more bonds. Carbon wants 4 bonds, oxygen wants 2, hydrogen wants 1."
            else -> "Check that each atom has the right number of bonds for its element."
        }
        AttemptOutcome.WRONG_STRUCTURE ->
            if (several) {
                val missing = validateSceneMolecules(ctx.molecules, MissionValidator.requiredMolecules(ctx.mission), ctx.atoms, ctx.bonds).missingMoleculeIds
                val names = missing.distinct().map { id -> ctx.molecules.firstOrNull { it.moleculeId == id }?.displayName ?: id }
                "Some atoms are bonded to the wrong partners. Still to build: ${names.joinToString(", ")}."
            } else if (showMe) "Watch the target shape — try to match the way $targetName's atoms connect."
            else "The atoms are connected, but the shape doesn't match $targetName yet. Try a different bond pattern."
        AttemptOutcome.UNBALANCED_REACTION ->
            "The reactants and products don't balance yet — every atom on the left needs to appear on the right."
        AttemptOutcome.SUCCESS -> "That looks right! Press Check to finish."
        AttemptOutcome.OTHER -> "Take another look at your scene. What does the mission ask for?"
    }
}
