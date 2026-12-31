package com.sparklab.engine.content

import com.sparklab.engine.chem.Molecule3D
import com.sparklab.engine.game.CheckMessage
import com.sparklab.engine.game.MissionValidator
import com.sparklab.engine.game.MoleculeShape
import com.sparklab.engine.game.PartsBuilder
import com.sparklab.engine.game.PartsLayout
import com.sparklab.engine.game.explanationText
import com.sparklab.engine.model.BondGraph
import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.MoleculePart
import com.sparklab.engine.model.SceneBond
import com.sparklab.engine.model.SceneState
import java.io.File
import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Plays the advanced missions (public/data/advanced.json) the way a player would. */
class AdvancedContentTest {
    private val content by lazy {
        val dir = File(System.getProperty("sparklab.webDataDir") ?: error("run via Gradle"))
        ContentParser.parse(readFile = { dir.resolve(it).readText() })
    }
    private val missions by lazy { content.missions.filter { it.parts != null } }

    /** A bench that obeys the same rules as the screen. */
    private inner class Bench {
        var scene = SceneState()
        private var next = 0

        fun add(part: String): List<String> {
            val (atoms, bonds) = PartsBuilder.spawn(content.partById(part) ?: PartsBuilder.single(part), { content.elementBySymbol(it)!!.atomicNumber }) { "x${next++}" }
            scene = scene.copy(atoms = scene.atoms + atoms, bonds = scene.bonds + bonds)
            return atoms.map { it.id }
        }

        fun join(a: String, b: String, type: BondType = BondType.COVALENT_SINGLE) {
            assertNull(PartsBuilder.fullAtom(scene, a, b), "no room between $a and $b")
            scene = scene.copy(bonds = scene.bonds + SceneBond("x${next++}", a, b, BondType.COVALENT_SINGLE))
            val moved = PartsLayout.join(scene, a, b)
            scene = scene.copy(atoms = scene.atoms.map { atom -> moved[atom.id]?.let { atom.copy(x = it.x, y = it.y) } ?: atom })
            if (type != BondType.COVALENT_SINGLE) {
                val bond = PartsBuilder.bondBetween(scene, a, b)!!
                assertTrue(type in PartsBuilder.choices(scene, bond))
                scene = scene.copy(bonds = scene.bonds - bond + bond.copy(bondType = type))
            }
        }

        fun result(missionId: String) = MissionValidator.check(content.missionById(missionId)!!, scene, content)
    }

    private fun Bench.chain(vararg symbols: String): List<String> {
        val ids = symbols.map { add(it).single() }
        ids.zipWithNext { a, b -> join(a, b) }
        return ids
    }

    @Test fun `content is complete`() {
        assertEquals(22, missions.size)
        for (id in listOf("advanced", "amino")) {
            assertEquals(content.missions.filter { it.worldId == id }.map { it.missionId }.toSet(), content.worldById(id)!!.missionIds.toSet())
        }
        for (m in missions) {
            val target = assertNotNull(content.moleculeById(m.allowedMolecules.single()))
            assertEquals(target.formulaHill, plain(PartsBuilder.formula(target)))
            assertEquals(target.allowedBondGraph.nodes.size, target.coords2d!!.size)
            assertEquals(target.allowedBondGraph.nodes.size, target.coords3d!!.size)
            assertEquals(3, m.hints.size)
            assertNotNull(content.explanationText(listOf("explanation_${target.moleculeId}")))
            // Every atom's bonds and hydrogens add up, so the automatic hydrogens can reproduce it.
            val g = target.allowedBondGraph
            for (i in PartsBuilder.heavyAtoms(g)) {
                val sticks = g.edges.filter { it.from == i || it.to == i }.sumOf { Molecule3D.sticks(it.type).size }
                assertEquals(PartsBuilder.valence(g.nodes[i].elementId), sticks, "${target.moleculeId} atom $i")
            }
            assertEquals(PartsBuilder.heavyAtoms(g).indices.toList(), PartsBuilder.heavyAtoms(g), "heavy atoms first")
            val atoms = Molecule3D.atoms(target)
            for (e in g.edges) {
                val (a, b) = atoms[e.from] to atoms[e.to]
                assertTrue(hypot(hypot(a.x - b.x, a.y - b.y), a.z - b.z) in 0.9..1.9, "${target.moleculeId} ${e.from}-${e.to}")
            }
        }
        for (p in content.parts) assertEquals(p.nodes.size, p.coords.size, p.partId)
    }

    private fun plain(formula: String) = formula.map { if (it in '₀'..'₉') '0' + (it - '₀') else it }.joinToString("")

    @Test fun `ethanol passes and its isomer is recognised`() {
        val good = Bench().apply { chain("C", "C", "O") }
        assertTrue(good.result("a01_ethanol").passed)
        assertEquals(listOf("CH₃", "CH₂", "OH"), good.scene.atoms.map { PartsBuilder.label(good.scene, it.id) })
        assertEquals("H₂O", Bench().run { val o = add("O").single(); PartsBuilder.label(scene, o) })
        val ether = Bench().apply { chain("C", "O", "C") }
        assertEquals(CheckMessage.PartsIsomer("ethanol"), ether.result("a01_ethanol").message)
    }

    @Test fun `wrong benches say what is wrong`() {
        assertEquals(CheckMessage.PartsEmpty, Bench().result("a01_ethanol").message)
        assertEquals(CheckMessage.PartsSeparate(3), Bench().apply { add("C"); add("C"); add("O") }.result("a01_ethanol").message)
        assertEquals(CheckMessage.PartsFormula("C₂H₆", "C₂H₆O"), Bench().apply { chain("C", "C") }.result("a01_ethanol").message)
        // Glycine without its double bond.
        val acid = Bench().apply { val c = chain("N", "C", "C", "O"); join(c[2], add("O").single()) }
        assertEquals(CheckMessage.PartsHydrogens("C₂H₇NO₂", "C₂H₅NO₂"), acid.result("a02_glycine").message)
    }

    @Test fun `glycine and alanine need the acid group and the right side chain`() {
        fun acid(sideChainOn: Int?) = Bench().apply {
            val (n, a, c, o) = chain("N", "C", "C", "O")
            join(c, add("O").single(), BondType.COVALENT_DOUBLE)
            sideChainOn?.let { join(listOf(n, a, c, o)[it], add("C").single()) }
        }
        assertTrue(acid(null).result("a02_glycine").passed)
        assertTrue(acid(1).result("a03_alanine").passed)
        assertEquals(CheckMessage.PartsIsomer("alanine"), acid(0).result("a03_alanine").message) // methyl on N
        assertEquals(CheckMessage.PartsIsomer("alanine"), acid(3).result("a03_alanine").message) // methyl ester
    }

    @Test fun `a full atom takes no more bonds`() {
        val b = Bench()
        val (c, o) = b.chain("C", "O")
        val other = b.add("O").single()
        b.join(c, other, BondType.COVALENT_DOUBLE)
        assertEquals(other, PartsBuilder.fullAtom(b.scene, other, b.add("C").single()))
        assertEquals(listOf(BondType.COVALENT_SINGLE, BondType.COVALENT_DOUBLE), PartsBuilder.choices(b.scene, PartsBuilder.bondBetween(b.scene, c, other)!!))
        assertEquals(1, PartsBuilder.hydrogens(b.scene, o))
    }

    private fun caffeine(steps: List<Int>, swapBridge: Boolean = false) = Bench().apply {
        val ring = add("uracil_ring")
        val bridge = add("n_c_n_bridge").let { if (swapBridge) it.reversed() else it }
        val methyl = List(3) { add("C").single() }
        // Ring atoms: N1 C2 N3 C4 C5 C6; bridge: N7 C8 =N9.
        val free = if (swapBridge) bridge[2] else bridge[0]
        val joins = listOf(ring[4] to bridge[0], ring[3] to bridge[2], ring[0] to methyl[0], ring[2] to methyl[1], free to methyl[2])
        for (i in steps) join(joins[i].first, joins[i].second)
    }

    @Test fun `caffeine can be built in any order and is always drawn well`() {
        val rnd = Random(3)
        repeat(60) {
            val order = (0..4).shuffled(rnd)
            val b = caffeine(order)
            assertTrue(b.result("a04_caffeine").passed, "$order: ${b.result("a04_caffeine").message}")
            assertEquals(1, MoleculeShape.pieces(b.scene).size)
            assertTidy(b.scene, "caffeine $order")
        }
    }

    @Test fun `caffeine with the bridge turned round is an isomer`() {
        assertEquals(CheckMessage.PartsIsomer("caffeine"), caffeine(listOf(0, 1, 2, 3, 4), swapBridge = true).result("a04_caffeine").message)
    }

    private fun assertTidy(scene: SceneState, what: String) {
        for (i in scene.atoms.indices) for (j in i + 1 until scene.atoms.size) {
            val a = scene.atoms[i]
            val b = scene.atoms[j]
            val d = hypot(a.x - b.x, a.y - b.y) / PartsLayout.BOND
            if (PartsBuilder.bondBetween(scene, a.id, b.id) != null) assertTrue(d in 0.85f..1.15f, "$what: bond $i-$j is $d long")
            else assertTrue(d > 1.2f, "$what: atoms $i and $j are $d apart")
        }
    }

    /** Where a part sits inside a target: part atom to target atom, bond orders included. */
    private fun embed(part: MoleculePart, g: BondGraph, taken: Set<Int>): List<Int>? {
        fun order(a: Int, b: Int) = g.edges.firstOrNull { (it.from == a && it.to == b) || (it.from == b && it.to == a) }?.let { Molecule3D.sticks(it.type).size }
        fun place(at: List<Int>): List<Int>? {
            if (at.size == part.nodes.size) return at
            for (n in PartsBuilder.heavyAtoms(g)) {
                if (n in taken || n in at || g.nodes[n].elementId != part.nodes[at.size]) continue
                val here = at + n
                if (part.bonds.any { (a, b, o) -> maxOf(a, b) == at.size && order(here[a], here[b]) != o }) continue
                place(here)?.let { return it }
            }
            return null
        }
        return place(emptyList())
    }

    @Test fun `every molecule can be built from its tray in any order and is drawn well`() {
        val rnd = Random(11)
        for (m in missions) repeat(12) { round ->
            val g = content.moleculeById(m.allowedMolecules.single())!!.allowedBondGraph
            val b = Bench()
            val idOf = HashMap<Int, String>()
            for (p in m.parts!!) {
                val at = assertNotNull(embed(content.partById(p)!!, g, idOf.keys), "${m.missionId} doesn't contain $p")
                b.add(p).forEachIndexed { i, id -> idOf[at[i]] = id }
            }
            for (n in PartsBuilder.heavyAtoms(g)) if (n !in idOf) idOf[n] = b.add(g.nodes[n].elementId).single()
            for (e in g.edges.shuffled(rnd)) {
                val x = idOf[e.from] ?: continue
                val y = idOf[e.to] ?: continue
                if (PartsBuilder.bondBetween(b.scene, x, y) == null) b.join(x, y, e.type)
            }
            val result = b.result(m.missionId)
            assertTrue(result.passed, "${m.missionId}: ${result.message}")
            assertTidy(b.scene, "${m.missionId} round $round")
        }
    }

    @Test fun `either drawing of a benzene ring, histidine and arginine is right`() {
        fun acid(b: Bench, sideChain: Bench.(alpha: String) -> Unit) = b.apply { val base = add("amino_backbone"); sideChain(base[1]) }
        // The ring joined at an atom where its double bonds fall the other way round.
        for (i in 0..1) assertTrue(acid(Bench()) { a -> val ring = add("benzene_ring"); val c = add("C").single(); join(a, c); join(c, ring[i]) }.result("aa_phenylalanine").passed)
        // Both ring carbons beside a single nitrogen give histidine; the one between the nitrogens doesn't.
        for ((i, right) in listOf(0 to true, 4 to true, 2 to false)) {
            val b = acid(Bench()) { a -> val ring = add("imidazole_ring"); val c = add("C").single(); join(a, c); join(c, ring[i]) }
            assertEquals(right, b.result("aa_histidine").passed, "ring atom $i")
        }
        for (inner in listOf(true, false)) {
            val b = acid(Bench()) { a ->
                val c = List(4) { add("C").single() }
                val n = List(3) { add("N").single() }
                join(a, c[0]); join(c[0], c[1]); join(c[1], c[2]); join(c[2], n[0])
                join(n[0], c[3], if (inner) BondType.COVALENT_DOUBLE else BondType.COVALENT_SINGLE)
                join(c[3], n[1], if (inner) BondType.COVALENT_SINGLE else BondType.COVALENT_DOUBLE)
                join(c[3], n[2])
            }
            assertTrue(b.result("aa_arginine").passed, "double bond inside: $inner")
        }
        // Tyrosine's –OH must sit opposite the chain.
        for (i in 1..5) {
            val b = acid(Bench()) { a -> val ring = add("benzene_ring"); val c = add("C").single(); join(a, c); join(c, ring[0]); join(ring[i], add("O").single()) }
            assertEquals(i == 3, b.result("aa_tyrosine").passed, "OH on ring atom $i")
        }
        // Leucine is not isoleucine.
        val leucine = acid(Bench()) { a -> val c = List(4) { add("C").single() }; join(a, c[0]); join(c[0], c[1]); join(c[1], c[2]); join(c[1], c[3]) }
        assertTrue(leucine.result("aa_leucine").passed)
        assertEquals(CheckMessage.PartsIsomer("isoleucine"), leucine.result("aa_isoleucine").message)
    }

    @Test fun `the sorting round has all twenty, nine of them essential`() {
        val sort = content.missionById("aa_sort")!!
        val (essential, non) = sort.bins.map { it.moleculeIds }
        assertEquals(9, essential.size)
        assertEquals(11, non.size)
        val built = missions.filter { it.worldId == "amino" }.map { it.allowedMolecules.single() }
        assertEquals(built.toSet(), (essential + non).toSet())
        // The cards show the three-letter codes.
        for (id in built) assertEquals(3, content.moleculeById(id)!!.synonyms.first().length, id)
        // The fact shown after building each one agrees with the sorting.
        for (id in essential + non) {
            val text = content.explanationText(listOf("explanation_$id"))!!
            assertEquals(id in non, "nonessential" in text, id)
        }
        val answers = essential.associateWith { 0 } + non.associateWith { 1 }
        assertEquals(emptySet(), MissionValidator.misplaced(sort, answers))
        assertEquals(setOf("lysine", "serine"), MissionValidator.misplaced(sort, answers + ("lysine" to 1) + ("serine" to 0)))
    }

    @Test fun `random building never piles atoms up`() {
        repeat(150) { seed ->
            val rnd = Random(seed)
            val b = Bench()
            repeat(rnd.nextInt(3, 13)) { b.add(listOf("C", "C", "N", "O").random(rnd)) }
            // Chains and branches, no rings.
            while (true) {
                val pieces = MoleculeShape.pieces(b.scene).map { ids -> ids.filter { PartsBuilder.hydrogens(b.scene, it) > 0 } }.filter { it.isNotEmpty() }
                if (pieces.size < 2) break
                val (p, q) = pieces.shuffled(rnd)
                b.join(p.random(rnd), q.random(rnd))
            }
            for (i in b.scene.atoms) for (j in b.scene.atoms) if (i.id < j.id) {
                assertTrue(hypot(i.x - j.x, i.y - j.y) > 0.7f * PartsLayout.BOND, "seed $seed: ${b.scene.atoms.size} atoms, ${hypot(i.x - j.x, i.y - j.y)}")
            }
        }
    }

    @Test fun `pieces are set out inside the screen without touching`() {
        val b = Bench().apply { add("uracil_ring"); add("n_c_n_bridge"); repeat(3) { add("C") } }
        for ((w, h) in listOf(360f to 420f, 700f to 220f, 200f to 200f)) {
            val placed = PartsLayout.arrange(b.scene, w, h, 1.2f)
            for (a in b.scene.atoms) {
                val p = placed.at.getValue(a.id)
                val r = PartsLayout.ATOM_RADIUS - 0.5f
                assertTrue(p.x - r >= 0f && p.y - r >= 0f && p.x + r <= w / placed.scale && p.y + r <= h / placed.scale, "$w×$h ${a.elementId} at $p")
                for (c in b.scene.atoms) if (c.id != a.id) assertTrue(placed.at.getValue(c.id).let { hypot(it.x - p.x, it.y - p.y) } > 2 * r)
            }
        }
    }
}
