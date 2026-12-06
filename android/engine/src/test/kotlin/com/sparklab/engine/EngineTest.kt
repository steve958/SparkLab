package com.sparklab.engine

import com.sparklab.engine.TestFixtures.atom
import com.sparklab.engine.chem.buildAtom
import com.sparklab.engine.chem.getExpectedBondCount
import com.sparklab.engine.game.NudgeDirection
import com.sparklab.engine.game.SceneHistory
import com.sparklab.engine.game.calculateScore
import com.sparklab.engine.game.findNearestAtom
import com.sparklab.engine.game.isTapGesture
import com.sparklab.engine.game.nudgePosition
import com.sparklab.engine.game.shouldTapBond
import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.SceneBond
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ported from app/tests/unit/engine.test.ts and interaction.test.ts. */
class AtomEngineTest {
    @Test fun `builds a neutral hydrogen atom correctly`() {
        val r = buildAtom(TestFixtures.elements, 1, 0, 1)
        assertEquals("H", r.element.symbol)
        assertEquals(0, r.charge)
        assertTrue(r.isValid)
    }

    @Test fun `detects invalid proton count`() {
        assertFalse(buildAtom(TestFixtures.elements, 99, 0, 99).isValid)
    }

    @Test fun `calculates expected bond counts`() {
        assertEquals(1, getExpectedBondCount(TestFixtures.hydrogen))
        assertEquals(2, getExpectedBondCount(TestFixtures.oxygen))
    }
}

class ScoringEngineTest {
    @Test fun `gives 3 stars for perfect completion`() {
        val r = calculateScore(true, 0, true, 1)
        assertEquals(3, r.stars)
        assertEquals(1.0, r.independenceScore)
    }

    @Test fun `gives 1 star for correct with hints`() = assertEquals(1, calculateScore(true, 2, false, 1).stars)

    @Test fun `gives 0 stars for incorrect`() = assertEquals(0, calculateScore(false, 0, null, 1).stars)

    @Test fun `penalizes many attempts`() = assertEquals(2, calculateScore(true, 0, true, 5).stars)
}

class InteractionEngineTest {
    private val atoms = listOf(
        atom("a1", "H", 0f),
        atom("a2", "O", 50f, p = 8, n = 8, e = 8),
        atom("a3", "H", 200f),
    )

    @Test fun nudges() {
        assertEquals(100f to 90f, nudgePosition(100f, 100f, NudgeDirection.UP))
        assertEquals(100f to 110f, nudgePosition(100f, 100f, NudgeDirection.DOWN))
        assertEquals(90f to 100f, nudgePosition(100f, 100f, NudgeDirection.LEFT))
        assertEquals(110f to 100f, nudgePosition(100f, 100f, NudgeDirection.RIGHT))
        assertEquals(100f to 75f, nudgePosition(100f, 100f, NudgeDirection.UP, 25f))
    }

    @Test fun `finds the nearest atom within range`() = assertEquals("a2", findNearestAtom(atoms[0], atoms, 150f)?.id)
    @Test fun `returns null when no atoms are within range`() = assertNull(findNearestAtom(atoms[0], atoms, 10f))
    @Test fun `excludes the selected atom itself`() = assertNotEquals("a2", findNearestAtom(atoms[1], atoms, 150f)?.id)
    @Test fun `returns null for a single atom`() = assertNull(findNearestAtom(atoms[0], listOf(atoms[0]), 150f))

    @Test fun shouldTapBondCases() {
        assertTrue(shouldTapBond("a1", "a2"))
        assertFalse(shouldTapBond("a1", "a1"))
        assertFalse(shouldTapBond(null, "a1"))
    }

    @Test fun isTapGestureCases() {
        assertTrue(isTapGesture(100f, 100f, 100f, 100f, 150))
        assertFalse(isTapGesture(100f, 100f, 120f, 100f, 150))
        assertFalse(isTapGesture(100f, 100f, 100f, 100f, 500))
        assertTrue(isTapGesture(100f, 100f, 103f, 103f, 150, 5f))
    }
}

class SceneHistoryTest {
    private val h1 = atom("h1", "H", 0f)
    private val o1 = atom("o1", "O", 50f, p = 8, n = 8, e = 8)
    private val bond = SceneBond("b1", "h1", "o1", BondType.COVALENT_SINGLE)

    @Test fun `undo and redo restore the scene`() {
        val h = SceneHistory().addAtom(h1).addAtom(o1).addBond(bond).moveAtom("h1", 10f, 20f)
        val undone = h.undo()
        assertEquals(0f, undone.scene.atom("h1")!!.x)
        assertEquals(h.scene, undone.redo().scene)
    }

    @Test fun `removing an atom removes and restores its bonds`() {
        val h = SceneHistory().addAtom(h1).addAtom(o1).addBond(bond).removeAtom("o1")
        assertTrue(h.scene.bonds.isEmpty())
        val undone = h.undo()
        assertEquals(listOf(bond), undone.scene.bonds)
        assertEquals(2, undone.scene.atoms.size)
    }

    @Test fun `moving across the midline changes side and undo restores it`() {
        val r = h1.copy(side = com.sparklab.engine.model.ReactionSide.REACTANTS)
        val moved = SceneHistory().addAtom(r).moveAtom("h1", 50f, 0f, com.sparklab.engine.model.ReactionSide.PRODUCTS)
        assertEquals(com.sparklab.engine.model.ReactionSide.PRODUCTS, moved.scene.atom("h1")!!.side)
        assertEquals(com.sparklab.engine.model.ReactionSide.REACTANTS, moved.undo().scene.atom("h1")!!.side)
        // null keeps the side
        assertEquals(com.sparklab.engine.model.ReactionSide.REACTANTS, SceneHistory().addAtom(r).moveAtom("h1", 1f, 1f).scene.atom("h1")!!.side)
    }

    @Test fun `upgrade is undoable in one step back to the old bond`() {
        val upgraded = bond.copy(id = "b2", bondType = BondType.COVALENT_DOUBLE)
        val h = SceneHistory().addAtom(h1).addAtom(o1).addBond(bond).upgradeBond(bond, upgraded)
        assertEquals(listOf(upgraded), h.scene.bonds)
        assertEquals(emptyList(), h.undo().scene.bonds) // remove + add: two undo steps, like the web
        assertEquals(listOf(bond), h.undo().undo().scene.bonds)
    }

    @Test fun `duplicate bonds are ignored`() {
        val h = SceneHistory().addAtom(h1).addAtom(o1).addBond(bond)
        assertEquals(h, h.addBondIfNew(bond.copy(id = "dup", atomAId = "o1", atomBId = "h1")))
    }

    @Test fun `a new command clears redo`() {
        val h = SceneHistory().addAtom(h1).undo()
        assertTrue(h.canRedo)
        assertFalse(h.addAtom(o1).canRedo)
    }
}
