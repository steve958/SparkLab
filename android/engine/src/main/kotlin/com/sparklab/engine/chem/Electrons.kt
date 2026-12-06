package com.sparklab.engine.chem

import com.sparklab.engine.model.BondRule
import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.Element
import com.sparklab.engine.model.SceneAtom
import com.sparklab.engine.model.SceneState
import kotlin.math.abs
import kotlin.math.max

/**
 * Electron bookkeeping behind the zoomed-in views (charge pills, Lewis
 * dots, Bohr shells, stability ring/pulse). On the web this logic lives
 * inside the renderer (src/game/PixiApp.tsx: computeAtomCharge,
 * covalentBondOrderForAtom, isAtomStable, effectiveShellOccupancy,
 * chargeLabel, and drawValenceDots). It is lifted out here so it can be
 * unit-tested and shared by the Compose renderer and the a11y layer.
 */
object Electrons {

    /**
     * Formal charge from ionic bonds: the sum of each ionic bond's rule
     * delta for this atom's side. Zero for covalent or unbonded atoms.
     */
    fun formalCharge(atom: SceneAtom, scene: SceneState, rules: List<BondRule>): Int {
        var charge = 0
        for (bond in scene.bonds) {
            if (bond.bondType != BondType.IONIC) continue
            if (bond.atomAId != atom.id && bond.atomBId != atom.id) continue
            val partnerId = if (bond.atomAId == atom.id) bond.atomBId else bond.atomAId
            val partner = scene.atom(partnerId) ?: continue
            val rule = rules.firstOrNull {
                it.bondType == BondType.IONIC &&
                    ((it.atomA == atom.elementId && it.atomB == partner.elementId) ||
                        (it.atomB == atom.elementId && it.atomA == partner.elementId))
            } ?: continue
            charge += if (rule.atomA == atom.elementId) rule.formalChargeDeltaA else rule.formalChargeDeltaB
        }
        return charge
    }

    /** Sum of covalent bond orders on the atom (ionic bonds excluded). */
    fun covalentBondOrder(atomId: String, scene: SceneState): Int =
        scene.bonds.filter { (it.atomAId == atomId || it.atomBId == atomId) && it.bondType != BondType.IONIC }
            .sumOf { it.bondType.order }

    /** What the valence-dot layer draws for one atom. */
    data class ValenceState(
        val formalCharge: Int,
        val covalentBondOrder: Int,
        /** Unshared valence electrons, drawn as Lewis dots. */
        val loneElectrons: Int,
        /** Noble-gas configuration: ionic charge ≠ 0, or a full octet/duet through sharing. */
        val isStable: Boolean,
    )

    /** Null when the element has no main-group valence (nothing is drawn on the web either). */
    fun valenceState(atom: SceneAtom, element: Element, scene: SceneState, rules: List<BondRule>): ValenceState? {
        val valence = element.valenceElectronsMainGroup
        if (valence <= 0) return null
        val charge = formalCharge(atom, scene, rules)
        val bonded = covalentBondOrder(atom.id, scene)
        val lone = max(0, valence - charge - bonded)
        val octetTarget = if (element.symbol == "H" || element.symbol == "He") 2 else 8
        val stable = charge != 0 || 2 * bonded + lone == octetTarget
        return ValenceState(charge, bonded, lone, stable)
    }

    fun isAtomStable(atom: SceneAtom, element: Element, scene: SceneState, rules: List<BondRule>): Boolean =
        valenceState(atom, element, scene, rules)?.isStable ?: false

    /**
     * Neutral shells adjusted for ionic charge and covalent sharing:
     * cations lose outer electrons, anions gain them, and covalently shared
     * electrons are removed (the bond-flow layer draws them). Trailing empty
     * shells are dropped, so Na⁺ shows [2, 8].
     */
    fun effectiveShellOccupancy(baseShells: List<Int>, ionicCharge: Int, bondedCovalent: Int = 0): List<Int> {
        if (baseShells.isEmpty()) return baseShells
        if (ionicCharge == 0 && bondedCovalent == 0) return baseShells
        val shells = baseShells.toMutableList()
        fun removeFromOuter(count: Int) {
            var toRemove = count
            for (i in shells.indices.reversed()) {
                if (toRemove <= 0) break
                val r = minOf(shells[i], toRemove)
                shells[i] -= r
                toRemove -= r
            }
        }
        when {
            ionicCharge > 0 -> removeFromOuter(ionicCharge)
            ionicCharge < 0 -> shells[shells.lastIndex] += -ionicCharge
        }
        if (bondedCovalent > 0) removeFromOuter(bondedCovalent)
        while (shells.isNotEmpty() && shells.last() == 0) shells.removeAt(shells.lastIndex)
        return shells
    }

    /** Textbook charge notation: "+", "−", "2+", "2−" (U+2212 minus); "" for 0. */
    fun chargeLabel(charge: Int): String {
        if (charge == 0) return ""
        val sign = if (charge > 0) "+" else "−"
        val magnitude = abs(charge)
        return if (magnitude == 1) sign else "$magnitude$sign"
    }
}
