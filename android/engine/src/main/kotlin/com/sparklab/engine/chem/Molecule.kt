package com.sparklab.engine.chem

import com.sparklab.engine.model.Molecule
import com.sparklab.engine.model.SceneAtom
import com.sparklab.engine.model.SceneBond

/** Port of src/engine/molecule.ts. Explanations are English, as on the web. */
data class MoleculeValidationResult(
    val matches: Boolean,
    val matchedMoleculeId: String?,
    val explanation: String,
)

data class MultiMoleculeValidationResult(
    val matches: Boolean,
    /** Matched molecule id per connected component, in discovery order. */
    val matchedMoleculeIds: List<String>,
    /** Required ids not yet present, with multiplicity. */
    val missingMoleculeIds: List<String>,
    /** Components that match no known molecule (leftovers / partial builds). */
    val unmatchedComponents: Int,
    val explanation: String,
)

/**
 * Matches the whole scene, as one graph, against every known molecule and
 * returns the first match.
 *
 * Note: this answers "is the scene SOME known molecule?". Single-target
 * mission checks use [validateTargetMolecule] instead.
 */
fun validateSceneMolecule(molecules: List<Molecule>, atoms: List<SceneAtom>, bonds: List<SceneBond>): MoleculeValidationResult {
    if (atoms.isEmpty()) return MoleculeValidationResult(false, null, "No atoms in the scene.")

    val graph = GraphMatcher.buildSceneGraph(atoms, bonds)
    molecules.firstOrNull { GraphMatcher.isGraphMatch(graph, it.allowedBondGraph) }?.let {
        return MoleculeValidationResult(true, it.moleculeId, "You built ${it.displayName}!")
    }
    if (!GraphMatcher.isConnected(graph)) {
        return MoleculeValidationResult(false, null, "Your atoms are not all connected. Try linking them with bonds.")
    }
    return MoleculeValidationResult(
        false, null,
        "This structure does not match a known molecule. Check your bonds and atom counts.",
    )
}

data class TargetMoleculeValidationResult(
    val matches: Boolean,
    val matchedMoleculeId: String?,
    val explanation: String,
    /** Set when the scene IS a known molecule, just not the target (e.g. CO₂ in "Make Water"). */
    val wrongMoleculeId: String?,
)

/**
 * Single-target mission check: the scene must be the *target* molecule, not
 * just some known molecule. Port of validateTargetMolecule in molecule.ts.
 */
fun validateTargetMolecule(
    molecules: List<Molecule>,
    targetMoleculeId: String?,
    atoms: List<SceneAtom>,
    bonds: List<SceneBond>,
): TargetMoleculeValidationResult {
    val r = validateSceneMolecule(molecules, atoms, bonds)
    val wrong = r.matches && targetMoleculeId != null && r.matchedMoleculeId != targetMoleculeId
    return TargetMoleculeValidationResult(
        matches = r.matches && !wrong,
        matchedMoleculeId = r.matchedMoleculeId,
        explanation = r.explanation,
        wrongMoleculeId = if (wrong) r.matchedMoleculeId else null,
    )
}

/**
 * For missions with several build-molecule targets (e.g. water + NaCl side
 * by side). Each connected component is matched on its own, so separate
 * molecules are expected rather than flagged. Leftover partial structures
 * don't fail the check once every required molecule is present.
 */
fun validateSceneMolecules(
    knownMolecules: List<Molecule>,
    requiredMoleculeIds: List<String>,
    atoms: List<SceneAtom>,
    bonds: List<SceneBond>,
): MultiMoleculeValidationResult {
    if (atoms.isEmpty()) {
        return MultiMoleculeValidationResult(
            matches = false,
            matchedMoleculeIds = emptyList(),
            missingMoleculeIds = requiredMoleculeIds,
            unmatchedComponents = 0,
            explanation = "No atoms in the scene yet. Build the molecules listed in the mission.",
        )
    }

    val matched = mutableListOf<String>()
    var unmatched = 0
    for (component in GraphMatcher.findConnectedComponents(atoms, bonds)) {
        val id = GraphMatcher.matchComponentToMolecule(component, atoms, bonds, knownMolecules)
        if (id != null) matched += id else unmatched++
    }

    val have = matched.groupingBy { it }.eachCount()
    val missing = mutableListOf<String>()
    // Iterate required ids in first-seen order, like the web's Map.
    for ((id, needed) in requiredMoleculeIds.groupingBy { it }.eachCount()) {
        repeat(needed - (have[id] ?: 0)) { missing += id }
    }

    val explanation = when {
        missing.isNotEmpty() -> {
            val names = missing.map { id -> knownMolecules.firstOrNull { it.moleculeId == id }?.displayName ?: id }
            "Still need: ${names.joinToString(", ")}."
        }
        unmatched > 0 ->
            "Looks like you also have some leftover atoms. The required molecules are built — " +
                "you can clean up the extras or keep going."
        else -> "You built every required molecule!"
    }

    return MultiMoleculeValidationResult(missing.isEmpty(), matched, missing, unmatched, explanation)
}
