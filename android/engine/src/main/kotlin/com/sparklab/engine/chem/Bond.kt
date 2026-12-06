package com.sparklab.engine.chem

import com.sparklab.engine.content.bondRulesForPair
import com.sparklab.engine.model.AgeBand
import com.sparklab.engine.model.BondRule
import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.Element
import com.sparklab.engine.model.ElementCategory
import com.sparklab.engine.model.SceneBond

/** Port of src/engine/bond.ts. */
data class BondValidationResult(
    val valid: Boolean,
    val bondType: BondType?,
    val formalChargeA: Int,
    val formalChargeB: Int,
    // TODO(i18n): English, as on the web; move to string keys on both sides.
    val explanation: String,
    val geometryHint: String?,
)

/**
 * Bond order used for valence accounting. Ionic counts as 1, like single,
 * and there is no "upgrade from ionic" path in the curriculum (same as
 * `countBondOrder` in bond.ts and `bondTypeOrder` in PixiApp.tsx).
 */
val BondType.order: Int
    get() = when (this) {
        BondType.COVALENT_SINGLE, BondType.IONIC -> 1
        BondType.COVALENT_DOUBLE -> 2
        BondType.COVALENT_TRIPLE -> 3
    }

/**
 * Chooses the bond type for a pair of atoms from the authored rules.
 *
 * Picks the highest-slot-cost rule whose valence fits both atoms, i.e.
 * "a higher bond order wins when both atoms can support it":
 *   - two fresh O → O=O; O with one H already (peroxide) → O–O single;
 *   - fresh C–O → C=O (the triple doesn't fit O's max of 2); CO₂ uses this twice;
 *   - C with three H (methanol) → C–O single.
 *
 * [ageBand] is accepted for parity but unused: band filtering was removed
 * on the web because it hid valid alternatives (see bondRulesForPair).
 * [includeUpgradeOnly] also allows rules tagged `upgradeOnly` (C≡O), and is
 * used only by the bond-upgrade gesture.
 */
@Suppress("UNUSED_PARAMETER")
fun validateBond(
    rules: List<BondRule>,
    elementA: Element,
    elementB: Element,
    ageBand: AgeBand,
    existingBondsA: Int,
    existingBondsB: Int,
    includeUpgradeOnly: Boolean = false,
): BondValidationResult {
    val all = bondRulesForPair(rules, elementA.symbol, elementB.symbol)
    val applicable = if (includeUpgradeOnly) all else all.filterNot { it.upgradeOnly }

    if (applicable.isEmpty()) {
        return refused("${elementA.name} and ${elementB.name} do not form a bond in this lesson.")
    }

    val maxA = getMaxBonds(elementA)
    val maxB = getMaxBonds(elementB)

    val fitting = applicable.filter { existingBondsA + it.slotCostA <= maxA && existingBondsB + it.slotCostB <= maxB }
    if (fitting.isNotEmpty()) {
        // Same tie-break as the web's reduce: keep the first rule unless a later one is strictly costlier.
        val best = fitting.reduce { max, r ->
            if (maxOf(r.slotCostA, r.slotCostB) > maxOf(max.slotCostA, max.slotCostB)) r else max
        }
        return BondValidationResult(
            valid = true,
            bondType = best.bondType,
            formalChargeA = best.formalChargeDeltaA,
            formalChargeB = best.formalChargeDeltaB,
            explanation = "A ${best.bondType.serialName} bond forms between ${elementA.name} and ${elementB.name}.",
            geometryHint = best.geometryHint,
        )
    }

    // Nothing fits: blame the atom whose valence is exhausted under the first applicable rule.
    val explain = applicable.first()
    val exhausted = if (existingBondsA + explain.slotCostA > maxA) elementA else elementB
    return refused("${exhausted.name} cannot make any more bonds right now. It has used all its valence electrons.")
}

private fun refused(explanation: String) = BondValidationResult(
    valid = false,
    bondType = null,
    formalChargeA = 0,
    formalChargeB = 0,
    explanation = explanation,
    geometryHint = null,
)

/**
 * Simplified main-group maximum: the largest common oxidation state
 * magnitude, falling back to the valence electron count when that is 0.
 * An empty oxidation-state list (superheavy elements) yields 0, the same
 * outcome as the web's `Math.max()` of nothing (-Infinity): no bonds.
 */
fun getMaxBonds(element: Element): Int {
    if (element.category == ElementCategory.NOBLE_GAS) return 0
    if (element.symbol == "H") return 1
    if (element.symbol == "He") return 0
    if (element.commonOxidationStates.isEmpty()) return 0
    val maxOxidation = element.commonOxidationStates.maxOf { kotlin.math.abs(it) }
    return if (maxOxidation != 0) maxOxidation else element.valenceElectronsMainGroup
}

data class AtomBond(val bondType: BondType, val partnerId: String)

fun getBondsForAtom(atomId: String, bonds: List<SceneBond>): List<AtomBond> =
    bonds.filter { it.atomAId == atomId || it.atomBId == atomId }
        .map { AtomBond(it.bondType, if (it.atomAId == atomId) it.atomBId else it.atomAId) }

fun countBondOrder(bondTypes: Iterable<BondType>): Int = bondTypes.sumOf { it.order }

/** Total bond order on [atomId] (ionic counts 1); the value validateBond expects as existingBonds. */
fun bondOrderOf(atomId: String, bonds: List<SceneBond>): Int =
    countBondOrder(getBondsForAtom(atomId, bonds).map { it.bondType })

/** The JSON spelling, e.g. "covalent-double", used in explanations as on the web. */
val BondType.serialName: String
    get() = when (this) {
        BondType.IONIC -> "ionic"
        BondType.COVALENT_SINGLE -> "covalent-single"
        BondType.COVALENT_DOUBLE -> "covalent-double"
        BondType.COVALENT_TRIPLE -> "covalent-triple"
    }
