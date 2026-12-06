package com.sparklab.engine.chem

import com.sparklab.engine.model.Element
import com.sparklab.engine.model.ElementCategory
import kotlin.math.min

/** Port of src/engine/atom.ts. */
data class AtomStructure(
    val element: Element,
    val protons: Int,
    val neutrons: Int,
    val electrons: Int,
    val charge: Int,
    val massNumber: Int,
    val isValid: Boolean,
    // TODO(i18n): the web engine returns English; move to string keys on both sides.
    val explanation: String,
)

fun buildAtom(elements: List<Element>, protons: Int, neutrons: Int, electrons: Int): AtomStructure {
    val element = elements.firstOrNull { it.atomicNumber == protons }
    val charge = electrons - protons
    val massNumber = protons + neutrons

    if (element == null) {
        return AtomStructure(
            element = elements.first(), // same fallback as the web
            protons = protons,
            neutrons = neutrons,
            electrons = electrons,
            charge = charge,
            massNumber = massNumber,
            isValid = false,
            explanation = "There is no element with $protons protons. Check the periodic table!",
        )
    }

    val common = element.commonOxidationStates
    // Neutral atoms are always valid; otherwise the charge must be a common oxidation state.
    val isChargeValid = charge == 0 || charge in common
    val explanation = if (isChargeValid) {
        val sign = if (charge > 0) "+" else ""
        "${element.name} has $protons protons. With $electrons electrons, its charge is $sign$charge. " +
            "This is a common state for ${element.name}."
    } else {
        "${element.name} usually has charges like ${common.joinToString(", ")}. " +
            "A charge of $charge is unusual for this element."
    }

    return AtomStructure(element, protons, neutrons, electrons, charge, massNumber, isChargeValid, explanation)
}

fun getValenceElectrons(element: Element): Int = element.valenceElectronsMainGroup

fun getElectronShells(element: Element): List<Int> = element.shellOccupancy

/** Simplified main-group octet rule. */
fun getExpectedBondCount(element: Element): Int {
    val valence = element.valenceElectronsMainGroup
    if (element.category == ElementCategory.NOBLE_GAS) return 0
    if (element.symbol == "H" || element.symbol == "He") return if (valence == 1) 1 else 0
    return min(valence, 8 - valence)
}
