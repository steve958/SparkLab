package com.sparklab.engine.chem

import com.sparklab.engine.model.Molecule
import com.sparklab.engine.model.ReactantProduct
import com.sparklab.engine.model.Reaction
import com.sparklab.engine.model.ReactionSide
import com.sparklab.engine.model.SceneAtom
import com.sparklab.engine.model.SceneBond

/** Port of src/engine/reaction.ts. Explanations are English, as on the web. */
data class ReactionValidationResult(
    val conserved: Boolean,
    val reactantCounts: Map<String, Int>,
    val productCounts: Map<String, Int>,
    val explanation: String,
)

data class ReactionMissionValidationResult(
    val success: Boolean,
    val conservation: ReactionValidationResult,
    val productsValid: Boolean,
    val reactantsValid: Boolean,
    val explanation: String,
)

fun validateAtomConservation(reactants: List<SceneAtom>, products: List<SceneAtom>): ReactionValidationResult {
    val reactantCounts = countElements(reactants)
    val productCounts = countElements(products)
    val conserved = reactantCounts == productCounts
    val explanation = if (conserved) {
        "Great! The number of each type of atom is the same on both sides. Atoms are conserved!"
    } else {
        "The atom counts do not match. Remember: atoms cannot be created or destroyed in a chemical reaction."
    }
    return ReactionValidationResult(conserved, reactantCounts, productCounts, explanation)
}

fun countElements(atoms: List<SceneAtom>): Map<String, Int> = atoms.groupingBy { it.elementId }.eachCount()

/** Does the scene contain at least the atoms the reaction's conservation signature needs? */
@Suppress("UNUSED_PARAMETER") // bonds kept for signature parity with the web
fun matchReactionToScene(reaction: Reaction, atoms: List<SceneAtom>, bonds: List<SceneBond>): Pair<Boolean, String> {
    val counts = countElements(atoms)
    for ((element, count) in reaction.conservationSignature) {
        if ((counts[element] ?: 0) < count) {
            return false to "You need more $element atoms. This reaction needs $count $element atoms total."
        }
    }
    return true to "Your scene has the right atoms for this reaction!"
}

/**
 * Which side an atom is on: its stamped [SceneAtom.side] if any, otherwise
 * the legacy position rule (left of [centerX] = reactants).
 */
fun SceneAtom.reactionSide(centerX: Float): ReactionSide =
    side ?: if (x < centerX) ReactionSide.REACTANTS else ReactionSide.PRODUCTS

/**
 * Checks a reaction-mission scene: atoms are conserved across the two
 * sides, the product side forms the products in the right amounts (with no
 * extra atoms), and the reactant side forms the reactants. Success needs
 * conservation and valid products; reactant validity is a soft requirement
 * that only changes the explanation.
 */
fun validateReactionMission(
    reaction: Reaction,
    molecules: List<Molecule>,
    atoms: List<SceneAtom>,
    bonds: List<SceneBond>,
    centerX: Float,
): ReactionMissionValidationResult {
    val (reactantAtoms, productAtoms) = atoms.partition { it.reactionSide(centerX) == ReactionSide.REACTANTS }

    val conservation = validateAtomConservation(reactantAtoms, productAtoms)
    val productsValid = validateSide(reaction.products, productAtoms, bondsWithin(productAtoms, bonds), molecules)
    val reactantsValid = validateSide(reaction.reactants, reactantAtoms, bondsWithin(reactantAtoms, bonds), molecules)

    val explanation = when {
        !conservation.conserved -> conservation.explanation
        !productsValid ->
            "The atoms on the product side do not form the correct molecules. " +
                "Check your bonds and atom counts on the right side."
        !reactantsValid -> "Atoms are conserved, but the reactant molecules do not look right. Check the left side."
        else -> "Excellent! You correctly showed ${reaction.equationDisplay}. Atoms are conserved!"
    }

    return ReactionMissionValidationResult(
        success = conservation.conserved && productsValid,
        conservation = conservation,
        productsValid = productsValid,
        reactantsValid = reactantsValid,
        explanation = explanation,
    )
}

private fun bondsWithin(atoms: List<SceneAtom>, bonds: List<SceneBond>): List<SceneBond> {
    val ids = atoms.mapTo(HashSet()) { it.id }
    return bonds.filter { it.atomAId in ids && it.atomBId in ids }
}

/**
 * One side forms at least `coefficient` of each expected molecule, and its
 * total atom count equals exactly what the expected molecules need.
 */
private fun validateSide(
    expected: List<ReactantProduct>,
    atoms: List<SceneAtom>,
    bonds: List<SceneBond>,
    molecules: List<Molecule>,
): Boolean {
    if (atoms.isEmpty()) return false

    val found = GraphMatcher.findConnectedComponents(atoms, bonds)
        .mapNotNull { GraphMatcher.matchComponentToMolecule(it, atoms, bonds, molecules) }
        .groupingBy { it }.eachCount()

    if (expected.any { (found[it.moleculeId] ?: 0) < it.coefficient }) return false

    val expectedAtoms = expected.sumOf { exp ->
        (molecules.firstOrNull { it.moleculeId == exp.moleculeId }?.allowedBondGraph?.nodes?.size ?: 0) * exp.coefficient
    }
    return atoms.size == expectedAtoms
}
