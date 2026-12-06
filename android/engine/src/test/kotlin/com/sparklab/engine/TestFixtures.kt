package com.sparklab.engine

import com.sparklab.engine.model.AgeBand
import com.sparklab.engine.model.Block
import com.sparklab.engine.model.BondRule
import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.Element
import com.sparklab.engine.model.ElementCategory
import com.sparklab.engine.model.MatterState
import com.sparklab.engine.model.SceneAtom

/** Same fixtures as app/tests/unit/engine.test.ts. */
object TestFixtures {
    val hydrogen = Element(
        atomicNumber = 1, symbol = "H", name = "Hydrogen", group = 1, period = 1, block = Block.S,
        category = ElementCategory.NONMETAL, standardAtomicWeight = 1.008, stateAtStp = MatterState.GAS,
        shellOccupancy = listOf(1), valenceElectronsMainGroup = 1, commonOxidationStates = listOf(1, -1),
        electronegativityPauling = 2.2, colorToken = "#3b82f6", unlockWorld = "foundations",
        factCardKey = "fact_hydrogen", sourceRef = "NIST",
    )
    val oxygen = Element(
        atomicNumber = 8, symbol = "O", name = "Oxygen", group = 16, period = 2, block = Block.P,
        category = ElementCategory.NONMETAL, standardAtomicWeight = 15.999, stateAtStp = MatterState.GAS,
        shellOccupancy = listOf(2, 6), valenceElectronsMainGroup = 6, commonOxidationStates = listOf(-2),
        electronegativityPauling = 3.44, colorToken = "#ef4444", unlockWorld = "foundations",
        factCardKey = "fact_oxygen", sourceRef = "NIST",
    )
    val sodium = Element(
        atomicNumber = 11, symbol = "Na", name = "Sodium", group = 1, period = 3, block = Block.S,
        category = ElementCategory.ALKALI_METAL, standardAtomicWeight = 22.99, stateAtStp = MatterState.SOLID,
        shellOccupancy = listOf(2, 8, 1), valenceElectronsMainGroup = 1, commonOxidationStates = listOf(1),
        electronegativityPauling = 0.93, colorToken = "#dc2626", unlockWorld = "core",
        factCardKey = "fact_sodium", sourceRef = "NIST",
    )
    val elements = listOf(hydrogen, oxygen, sodium)

    val bondRules = listOf(
        BondRule(
            ruleId = "h-o-single", ageBand = AgeBand.AGES_8_10, atomA = "H", atomB = "O",
            bondType = BondType.COVALENT_SINGLE, maxOrder = 1, slotCostA = 1, slotCostB = 1,
            formalChargeDeltaA = 0, formalChargeDeltaB = 0, allowedWorlds = listOf("foundations"),
            explanationKey = "hint_h_o_bond",
        ),
    )

    fun atom(id: String, el: String, x: Float, y: Float = 0f, p: Int = 1, n: Int = 0, e: Int = 1) =
        SceneAtom(id = id, elementId = el, x = x, y = y, protons = p, neutrons = n, electrons = e)
}
