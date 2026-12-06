package com.sparklab.engine

import com.sparklab.engine.TestFixtures.atom
import com.sparklab.engine.chem.Electrons
import com.sparklab.engine.chem.countBondOrder
import com.sparklab.engine.chem.validateAtomConservation
import com.sparklab.engine.chem.validateBond
import com.sparklab.engine.chem.validateReactionMission
import com.sparklab.engine.chem.validateSceneMolecule
import com.sparklab.engine.chem.validateSceneMolecules
import com.sparklab.engine.model.AgeBand
import com.sparklab.engine.model.BondGraph
import com.sparklab.engine.model.BondGraph.Edge
import com.sparklab.engine.model.BondGraph.Node
import com.sparklab.engine.model.BondRule
import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.BondType.COVALENT_DOUBLE
import com.sparklab.engine.model.BondType.COVALENT_SINGLE
import com.sparklab.engine.model.BondType.IONIC
import com.sparklab.engine.model.Molecule
import com.sparklab.engine.model.ReactantProduct
import com.sparklab.engine.model.Reaction
import com.sparklab.engine.model.ReactionSide
import com.sparklab.engine.model.SceneAtom
import com.sparklab.engine.model.SceneBond
import com.sparklab.engine.model.SceneState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// Ported from app/tests/unit/engine.test.ts (Bond, Molecule, Reaction, Reaction Mission Validation).

internal fun molecule(id: String, name: String, nodes: List<String>, edges: List<Triple<Int, Int, BondType>>) = Molecule(
    moleculeId = id, displayName = name, formulaHill = id, ageBand = AgeBand.AGES_8_10,
    allowedBondGraph = BondGraph(nodes.map { Node(it) }, edges.map { Edge(it.first, it.second, it.third) }),
    synonyms = emptyList(), difficulty = 1, uses3dTemplate = false, factKey = "fact_$id",
)

internal fun bond(id: String, a: String, b: String, type: BondType = COVALENT_SINGLE) = SceneBond(id, a, b, type)

internal val water = molecule("water", "Water", listOf("O", "H", "H"), listOf(Triple(0, 1, COVALENT_SINGLE), Triple(0, 2, COVALENT_SINGLE)))
internal val nacl = molecule("sodium_chloride", "Sodium Chloride", listOf("Na", "Cl"), listOf(Triple(0, 1, IONIC)))
internal val h2 = molecule("hydrogen_gas", "Hydrogen Gas", listOf("H", "H"), listOf(Triple(0, 1, COVALENT_SINGLE)))
internal val o2 = molecule("oxygen_gas", "Oxygen Gas", listOf("O", "O"), listOf(Triple(0, 1, COVALENT_DOUBLE)))

class BondEngineTest {
    private val ooRules = listOf(
        BondRule("o-o-double", AgeBand.AGES_8_10, "O", "O", COVALENT_DOUBLE, 2, 2, 2, 0, 0, null, listOf("foundations"), "hint_o_o_double"),
        BondRule("o-o-single", AgeBand.AGES_8_10, "O", "O", COVALENT_SINGLE, 2, 1, 1, 0, 0, null, listOf("foundations"), "hint_o_o_single"),
    )

    @Test fun `validates H-O bond for age 8-10`() {
        val r = validateBond(TestFixtures.bondRules, TestFixtures.hydrogen, TestFixtures.oxygen, AgeBand.AGES_8_10, 0, 0)
        assertTrue(r.valid)
        assertEquals(COVALENT_SINGLE, r.bondType)
    }

    @Test fun `rejects invalid element pair`() {
        assertFalse(validateBond(TestFixtures.bondRules, TestFixtures.hydrogen, TestFixtures.sodium, AgeBand.AGES_8_10, 0, 0).valid)
    }

    @Test fun `counts bond orders correctly`() {
        assertEquals(7, countBondOrder(listOf(COVALENT_SINGLE, COVALENT_DOUBLE, BondType.COVALENT_TRIPLE, IONIC)))
    }

    @Test fun `picks O=O double for two fresh oxygens`() {
        val r = validateBond(ooRules, TestFixtures.oxygen, TestFixtures.oxygen, AgeBand.AGES_8_10, 0, 0)
        assertTrue(r.valid)
        assertEquals(COVALENT_DOUBLE, r.bondType)
    }

    @Test fun `falls through to O-O single when each O already has one bond (peroxide)`() {
        val r = validateBond(ooRules, TestFixtures.oxygen, TestFixtures.oxygen, AgeBand.AGES_8_10, 1, 1)
        assertTrue(r.valid)
        assertEquals(COVALENT_SINGLE, r.bondType)
    }

    @Test fun `refuses when valence is exhausted and blames the full atom`() {
        val r = validateBond(TestFixtures.bondRules, TestFixtures.hydrogen, TestFixtures.oxygen, AgeBand.AGES_8_10, 1, 0)
        assertFalse(r.valid)
        assertTrue("Hydrogen cannot make any more bonds" in r.explanation)
    }
}

class MoleculeEngineTest {
    private val waterAtoms = listOf(atom("o1", "O", 100f, 100f, 8, 8, 8), atom("h1", "H", 80f, 130f), atom("h2", "H", 120f, 130f))
    private val waterBonds = listOf(bond("b1", "o1", "h1"), bond("b2", "o1", "h2"))

    @Test fun `no known molecules means no match`() {
        assertFalse(validateSceneMolecule(emptyList(), waterAtoms, waterBonds).matches)
    }

    @Test fun `matches a water molecule`() {
        val r = validateSceneMolecule(listOf(h2, water), waterAtoms, waterBonds)
        assertTrue(r.matches)
        assertEquals("water", r.matchedMoleculeId)
    }

    @Test fun `detects disconnected atoms`() {
        val r = validateSceneMolecule(emptyList(), listOf(atom("a1", "H", 0f), atom("a2", "H", 100f)), emptyList())
        assertFalse(r.matches)
        assertTrue("not all connected" in r.explanation.lowercase())
    }

    @Test fun `validateSceneMolecules accepts disconnected required molecules`() {
        val atoms = waterAtoms + listOf(atom("na1", "Na", 400f, 100f, 11, 12, 11), atom("cl1", "Cl", 440f, 100f, 17, 18, 17))
        val bonds = waterBonds + bond("b3", "na1", "cl1", IONIC)
        val r = validateSceneMolecules(listOf(water, nacl), listOf("water", "sodium_chloride"), atoms, bonds)
        assertTrue(r.matches)
        assertEquals(listOf("sodium_chloride", "water"), r.matchedMoleculeIds.sorted())
        assertEquals(emptyList(), r.missingMoleculeIds)
    }

    @Test fun `validateSceneMolecules reports missing required molecules by display name`() {
        val r = validateSceneMolecules(listOf(water, nacl), listOf("water", "sodium_chloride"), waterAtoms, waterBonds)
        assertFalse(r.matches)
        assertEquals(listOf("sodium_chloride"), r.missingMoleculeIds)
        assertTrue("Sodium Chloride" in r.explanation)
        assertFalse("not all connected" in r.explanation.lowercase())
    }

    @Test fun `validateSceneMolecules counts multiplicity`() {
        val r = validateSceneMolecules(listOf(water), listOf("water", "water"), waterAtoms, waterBonds)
        assertFalse(r.matches)
        assertEquals(listOf("water"), r.missingMoleculeIds)
    }

    @Test fun `validateSceneMolecules matches an 8-atom molecule (ethane)`() {
        val ethane = molecule(
            "ethane", "Ethane", listOf("C", "C", "H", "H", "H", "H", "H", "H"),
            listOf(0 to 1, 0 to 2, 0 to 3, 0 to 4, 1 to 5, 1 to 6, 1 to 7).map { Triple(it.first, it.second, COVALENT_SINGLE) },
        )
        val atoms = listOf("c1", "c2", "h1", "h2", "h3", "h4", "h5", "h6").map { atom(it, if (it.startsWith("c")) "C" else "H", 0f) }
        val bonds = listOf("c1" to "c2", "c1" to "h1", "c1" to "h2", "c1" to "h3", "c2" to "h4", "c2" to "h5", "c2" to "h6")
            .mapIndexed { i, (a, b) -> bond("b$i", a, b) }
        val r = validateSceneMolecules(listOf(ethane), listOf("ethane"), atoms, bonds)
        assertTrue(r.matches)
        assertEquals(listOf("ethane"), r.matchedMoleculeIds)
    }

    @Test fun `matching ignores bond types like the web`() {
        // O–O single still "matches" O₂ (authored as double); bond types are enforced at bond creation.
        val r = validateSceneMolecule(listOf(o2), listOf(atom("o1", "O", 0f), atom("o2", "O", 10f)), listOf(bond("b", "o1", "o2")))
        assertTrue(r.matches)
    }
}

class ReactionEngineTest {
    private val waterFormation = Reaction(
        reactionId = "water_formation", ageBand = AgeBand.AGES_8_10,
        reactants = listOf(ReactantProduct("hydrogen_gas", 2), ReactantProduct("oxygen_gas", 1)),
        products = listOf(ReactantProduct("water", 2)),
        conditionTags = listOf("spark"), conservationSignature = mapOf("H" to 4, "O" to 2),
        equationDisplay = "2H₂ + O₂ → 2H₂O", animationTemplate = "combustion", energyChangeLabel = "exothermic",
        standardsTags = listOf("NGSS-5-PS1-4"),
    )
    private val molecules = listOf(water, h2, o2)

    private fun at(id: String, el: String, x: Float, side: ReactionSide? = null) = atom(id, el, x).copy(side = side)

    /** 2 H₂ + O₂ on the left (x < 400), 2 H₂O on the right. */
    private val correctAtoms = listOf(
        at("h1", "H", 100f), at("h2", "H", 150f), at("h3", "H", 100f), at("h4", "H", 150f),
        at("o1", "O", 250f), at("o2", "O", 300f),
        at("h5", "H", 500f), at("h6", "H", 550f), at("o3", "O", 525f),
        at("h7", "H", 500f), at("h8", "H", 550f), at("o4", "O", 525f),
    )
    private val correctBonds = listOf(
        bond("b1", "h1", "h2"), bond("b2", "h3", "h4"), bond("b3", "o1", "o2", COVALENT_DOUBLE),
        bond("b4", "o3", "h5"), bond("b5", "o3", "h6"), bond("b6", "o4", "h7"), bond("b7", "o4", "h8"),
    )

    @Test fun `validates atom conservation`() {
        val side = listOf(atom("a", "H", 0f), atom("b", "H", 0f), atom("c", "O", 0f))
        val r = validateAtomConservation(side, side.map { it.copy(id = it.id + "p") })
        assertTrue(r.conserved)
        assertEquals(2, r.reactantCounts["H"])
        assertEquals(2, r.productCounts["H"])
    }

    @Test fun `detects non-conservation`() {
        assertFalse(validateAtomConservation(listOf(atom("r", "H", 0f)), listOf(atom("p", "O", 0f))).conserved)
    }

    @Test fun `passes for correct water formation reaction`() {
        val r = validateReactionMission(waterFormation, molecules, correctAtoms, correctBonds, 400f)
        assertTrue(r.success)
        assertTrue(r.conservation.conserved)
        assertTrue(r.productsValid)
        assertTrue(r.reactantsValid)
    }

    @Test fun `fails when atoms are not conserved`() {
        val atoms = correctAtoms.filterNot { it.id in setOf("h3", "h4") }
        val bonds = correctBonds.filterNot { it.id == "b2" }
        val r = validateReactionMission(waterFormation, molecules, atoms, bonds, 400f)
        assertFalse(r.success)
        assertFalse(r.conservation.conserved)
    }

    @Test fun `fails when product molecules are wrong`() {
        val atoms = correctAtoms.take(6) + listOf(
            at("h5", "H", 500f), at("h6", "H", 550f), at("o3", "O", 500f), at("o4", "O", 550f), at("h7", "H", 600f), at("h8", "H", 650f),
        )
        val bonds = correctBonds.take(3) + listOf(bond("b4", "h5", "h6"), bond("b5", "o3", "o4", COVALENT_DOUBLE), bond("b6", "h7", "h8"))
        val r = validateReactionMission(waterFormation, molecules, atoms, bonds, 400f)
        assertFalse(r.success)
        assertTrue(r.conservation.conserved)
        assertFalse(r.productsValid)
    }

    @Test fun `fails with empty product side`() {
        val r = validateReactionMission(waterFormation, molecules, listOf(at("h1", "H", 100f), at("h2", "H", 150f)), listOf(bond("b1", "h1", "h2")), 400f)
        assertFalse(r.success)
        assertFalse(r.productsValid)
    }

    @Test fun `uses stamped side over position when both disagree`() {
        val stamped = correctAtoms.mapIndexed { i, a ->
            a.copy(x = 100f, side = if (i < 6) ReactionSide.REACTANTS else ReactionSide.PRODUCTS)
        }
        val r = validateReactionMission(waterFormation, molecules, stamped, correctBonds, 400f)
        assertTrue(r.success)
        assertTrue(r.reactantsValid)
    }

    @Test fun `extra atoms on the product side fail`() {
        val r = validateReactionMission(waterFormation, molecules, correctAtoms + at("x", "H", 700f), correctBonds, 400f)
        assertFalse(r.productsValid)
    }
}

class ElectronsTest {
    private val naClRule = BondRule("na-cl-ionic", AgeBand.AGES_11_14, "Na", "Cl", IONIC, 1, 1, 1, 1, -1, null, listOf("core"), "x")
    private val na = atom("na", "Na", 0f, p = 11, n = 12, e = 11)
    private val cl = atom("cl", "Cl", 50f, p = 17, n = 18, e = 17)
    private val salt = SceneState(listOf(na, cl), listOf(bond("b", "na", "cl", IONIC)))

    @Test fun `ionic bond gives formal charges from the rule`() {
        assertEquals(1, Electrons.formalCharge(na, salt, listOf(naClRule)))
        assertEquals(-1, Electrons.formalCharge(cl, salt, listOf(naClRule)))
    }

    @Test fun `charge labels use textbook notation`() {
        assertEquals("", Electrons.chargeLabel(0))
        assertEquals("+", Electrons.chargeLabel(1))
        assertEquals("−", Electrons.chargeLabel(-1))
        assertEquals("2+", Electrons.chargeLabel(2))
        assertEquals("2−", Electrons.chargeLabel(-2))
    }

    @Test fun `effective shells`() {
        assertEquals(listOf(2, 8), Electrons.effectiveShellOccupancy(listOf(2, 8, 1), 1))     // Na⁺
        assertEquals(listOf(2, 8, 8), Electrons.effectiveShellOccupancy(listOf(2, 8, 7), -1)) // Cl⁻
        assertEquals(listOf(2, 8, 6), Electrons.effectiveShellOccupancy(listOf(2, 8, 7), 0, 1)) // Cl in HCl
        assertEquals(listOf(2, 6), Electrons.effectiveShellOccupancy(listOf(2, 6), 0, 0))
    }

    @Test fun `water atoms are stable, a lone oxygen is not`() {
        val o = atom("o", "O", 0f, p = 8, n = 8, e = 8)
        val h1 = atom("h1", "H", 10f)
        val h2a = atom("h2", "H", 20f)
        val waterScene = SceneState(listOf(o, h1, h2a), listOf(bond("b1", "o", "h1"), bond("b2", "o", "h2")))
        val oState = Electrons.valenceState(o, TestFixtures.oxygen, waterScene, emptyList())!!
        assertEquals(4, oState.loneElectrons)
        assertTrue(oState.isStable)
        assertTrue(Electrons.isAtomStable(h1, TestFixtures.hydrogen, waterScene, emptyList()))
        assertFalse(Electrons.isAtomStable(o, TestFixtures.oxygen, SceneState(listOf(o)), emptyList()))
    }

    @Test fun `ionic partners count as stable`() {
        assertTrue(Electrons.isAtomStable(na, TestFixtures.sodium, salt, listOf(naClRule)))
    }
}

internal fun sceneOf(atoms: List<SceneAtom>, bonds: List<SceneBond> = emptyList()) = SceneState(atoms, bonds)
