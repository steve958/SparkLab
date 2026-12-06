package com.sparklab.engine

import com.sparklab.engine.chem.Bohr
import com.sparklab.engine.model.AgeBand
import com.sparklab.engine.model.BondRule
import com.sparklab.engine.model.BondType
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Bohr-zoom geometry (port of the PixiApp.tsx layer maths). */
class BohrTest {
    private val naCl = BondRule(
        ruleId = "na-cl-ionic", ageBand = AgeBand.AGES_8_10, atomA = "Na", atomB = "Cl",
        bondType = BondType.IONIC, maxOrder = 1, slotCostA = 1, slotCostB = 1,
        formalChargeDeltaA = 1, formalChargeDeltaB = -1, allowedWorlds = listOf("core"), explanationKey = "x",
    )

    @Test fun `fade is hidden below 1_6, full from 1_8, linear between`() {
        assertEquals(0f, Bohr.fade(1f))
        assertEquals(0f, Bohr.fade(1.6f))
        assertEquals(0.5f, Bohr.fade(1.7f), 1e-4f)
        assertEquals(1f, Bohr.fade(1.8f))
        assertEquals(1f, Bohr.fade(4f))
    }

    @Test fun `neutrons come from the rounded atomic weight`() {
        assertEquals(0, Bohr.neutrons(TestFixtures.hydrogen)) // 1.008 → 1 − 1
        assertEquals(8, Bohr.neutrons(TestFixtures.oxygen)) // 15.999 → 16 − 8
        assertEquals(12, Bohr.neutrons(TestFixtures.sodium)) // 22.99 → 23 − 11
    }

    @Test fun `nucleus has a floor radius and packs every nucleon inside`() {
        assertEquals(12f, Bohr.nucleusRadius(20f))
        assertEquals(42f * 0.42f, Bohr.nucleusRadius(42f), 1e-4f)
        assertEquals(listOf(Bohr.Point(0f, 0f)), Bohr.nucleonPositions(1, 12f))
        val pts = Bohr.nucleonPositions(23, 14f)
        assertEquals(23, pts.size)
        assertTrue(pts.all { sqrt(it.x * it.x + it.y * it.y) <= 14f * 0.85f + 1e-3f })
        assertEquals(1.4f, Bohr.nucleonDotRadius(1000, 12f))
    }

    @Test fun `shells sit between the nucleus and the atom rim`() {
        val radii = Bohr.shellRadii(3, 34f)
        assertEquals(3, radii.size)
        assertTrue(radii.zipWithNext().all { (a, b) -> a < b })
        assertTrue(radii.first() > Bohr.nucleusRadius(34f) && radii.last() < 34f * 0.93f)
    }

    @Test fun `shell electrons are evenly spaced and stop rotating with reduced motion`() {
        val e = Bohr.shellElectrons(8, 1, 2, 20f, 0f, reducedMotion = false)
        assertEquals(8, e.size)
        assertTrue(e.all { abs(sqrt(it.x * it.x + it.y * it.y) - 20f) < 1e-3f })
        assertEquals(
            Bohr.shellElectrons(2, 0, 1, 10f, 0f, reducedMotion = true),
            Bohr.shellElectrons(2, 0, 1, 10f, 5f, reducedMotion = true),
        )
    }

    @Test fun `sodium is the ionic donor whichever side it is on`() {
        assertTrue(Bohr.ionicDonorIsA(listOf(naCl), "Na", "Cl"))
        assertTrue(!Bohr.ionicDonorIsA(listOf(naCl), "Cl", "Na"))
    }

    @Test fun `bond flow draws one pair per bond order and one ionic electron`() {
        fun flow(type: BondType) = Bohr.bondFlow(0f, 0f, 20f, 120f, 0f, 20f, type, true, 0.3f, false)
        assertEquals(2, flow(BondType.COVALENT_SINGLE).size)
        assertEquals(4, flow(BondType.COVALENT_DOUBLE).size)
        assertEquals(6, flow(BondType.COVALENT_TRIPLE).size)
        assertEquals(1, flow(BondType.IONIC).size)
        // Visible bond under 16 units: nothing drawn.
        assertEquals(0, Bohr.bondFlow(0f, 0f, 20f, 50f, 0f, 20f, BondType.COVALENT_SINGLE, true, 0f, false).size)
    }

    @Test fun `ionic electron travels from donor to acceptor`() {
        val start = Bohr.bondFlow(0f, 0f, 20f, 120f, 0f, 20f, BondType.IONIC, donorIsA = true, timeSec = 0f, reducedMotion = false).single()
        assertEquals(20f, start.x, 1e-3f) // leaves A's rim
        val reversed = Bohr.bondFlow(0f, 0f, 20f, 120f, 0f, 20f, BondType.IONIC, donorIsA = false, timeSec = 0f, reducedMotion = false).single()
        assertEquals(100f, reversed.x, 1e-3f) // leaves B's rim
        val still = Bohr.bondFlow(0f, 0f, 20f, 120f, 0f, 20f, BondType.IONIC, true, 0.7f, reducedMotion = true).single()
        assertEquals(60f, still.x, 1e-3f) // reduced motion: parked mid-bond
    }
}
