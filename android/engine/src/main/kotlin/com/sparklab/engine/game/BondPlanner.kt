package com.sparklab.engine.game

import com.sparklab.engine.chem.bondOrderOf
import com.sparklab.engine.chem.order
import com.sparklab.engine.chem.validateBond
import com.sparklab.engine.model.AgeBand
import com.sparklab.engine.model.BondRule
import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.Element
import com.sparklab.engine.model.SceneBond
import com.sparklab.engine.model.SceneState

/** What should happen when the player connects two atoms. */
sealed interface BondPlan {
    /** Create a new bond of [bondType]. */
    data class Create(val bondType: BondType) : BondPlan

    /** Replace [existing] with a stronger bond of [bondType] (as remove + add, so undo stays symmetric). */
    data class Upgrade(val existing: SceneBond, val bondType: BondType) : BondPlan

    /** The atoms are already bonded and no stronger rule fits. */
    data class AlreadyStrongest(val existing: SceneBond) : BondPlan

    /** No rule for the pair, or no valence left. [explanation] is English, like the web's toast. */
    data class Refused(val explanation: String) : BondPlan
}

/**
 * The bond decision made when the player taps one atom then another, or
 * drops a drag-to-bond on a target. Lifted from the tap handler in the
 * web's src/game/PixiApp.tsx so the GameViewModel and tests share it.
 *
 *  - Already bonded → upgrade gesture: count valence without that bond,
 *    ask validateBond for the best rule INCLUDING upgradeOnly rules (C≡O),
 *    and upgrade only if it's strictly stronger.
 *  - Otherwise → validateBond with existing valence; refuse when it's
 *    invalid (no permissive single-bond fallback, as on the web).
 *
 * Difference from the web: if an atom's element can't be found, the web
 * silently creates a single bond; this refuses instead. With validated
 * content that can't happen in practice.
 */
fun planBond(
    rules: List<BondRule>,
    elementFor: (String) -> Element?,
    ageBand: AgeBand,
    scene: SceneState,
    atomAId: String,
    atomBId: String,
): BondPlan {
    require(atomAId != atomBId) { "Cannot bond an atom to itself" }
    val atomA = scene.atom(atomAId) ?: return BondPlan.Refused("Atom not found.")
    val atomB = scene.atom(atomBId) ?: return BondPlan.Refused("Atom not found.")
    val elementA = elementFor(atomA.elementId) ?: return BondPlan.Refused("Unknown element ${atomA.elementId}.")
    val elementB = elementFor(atomB.elementId) ?: return BondPlan.Refused("Unknown element ${atomB.elementId}.")

    val existing = scene.bonds.firstOrNull {
        (it.atomAId == atomAId && it.atomBId == atomBId) || (it.atomAId == atomBId && it.atomBId == atomAId)
    }

    if (existing != null) {
        val others = scene.bonds.filter { it.id != existing.id }
        val result = validateBond(
            rules, elementA, elementB, ageBand,
            bondOrderOf(atomAId, others), bondOrderOf(atomBId, others),
            includeUpgradeOnly = true,
        )
        val type = result.bondType
        return if (result.valid && type != null && type.order > existing.bondType.order) {
            BondPlan.Upgrade(existing, type)
        } else {
            BondPlan.AlreadyStrongest(existing)
        }
    }

    val result = validateBond(
        rules, elementA, elementB, ageBand,
        bondOrderOf(atomAId, scene.bonds), bondOrderOf(atomBId, scene.bonds),
    )
    val type = result.bondType
    return if (result.valid && type != null) BondPlan.Create(type) else BondPlan.Refused(result.explanation)
}

/**
 * The soft rings shown around every other atom while one is selected:
 * true = tapping it next would bond, false = the engine would refuse.
 * Atoms already bonded to the selection are left out. Port of
 * drawConnectionHints in PixiApp.tsx, which counts only COVALENT bond
 * order (not ionic), unlike the tap path; kept identical to the web.
 */
fun connectionHints(
    rules: List<BondRule>,
    elementFor: (String) -> Element?,
    ageBand: AgeBand,
    scene: SceneState,
    selectedAtomId: String,
): Map<String, Boolean> {
    val source = scene.atom(selectedAtomId) ?: return emptyMap()
    val sourceElement = elementFor(source.elementId) ?: return emptyMap()
    val sourceOrder = com.sparklab.engine.chem.Electrons.covalentBondOrder(selectedAtomId, scene)
    val bondedTo = scene.bondsOf(selectedAtomId).map { if (it.atomAId == selectedAtomId) it.atomBId else it.atomAId }.toSet()
    return scene.atoms.asSequence()
        .filter { it.id != selectedAtomId && it.id !in bondedTo }
        .mapNotNull { target ->
            val element = elementFor(target.elementId) ?: return@mapNotNull null
            val targetOrder = com.sparklab.engine.chem.Electrons.covalentBondOrder(target.id, scene)
            target.id to validateBond(rules, sourceElement, element, ageBand, sourceOrder, targetOrder).valid
        }.toMap()
}
