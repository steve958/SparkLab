package com.sparklab.engine.content

import com.sparklab.engine.game.MoleculeShape
import com.sparklab.engine.game.SceneCommand
import com.sparklab.engine.game.SceneHistory
import com.sparklab.engine.game.SceneTidy
import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.SceneAtom
import com.sparklab.engine.model.SceneBond
import com.sparklab.engine.model.SceneState
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Atoms are dropped anywhere and bonded one by one, as a player would; the result must look like a textbook. */
class SceneTidyTest {
    private val content by lazy {
        val dir = File(System.getProperty("sparklab.webDataDir") ?: error("run via Gradle"))
        ContentParser.parse(readFile = { dir.resolve(it).readText() })
    }
    // Period-scaled radii as drawn by SceneRenderer.
    private val scale = mapOf(1 to 25f, 2 to 29f, 3 to 34f, 4 to 38f, 5 to 40f, 6 to 42f, 7 to 44f)
    private val radius = { e: String -> scale.getValue(content.elementBySymbol(e)!!.period) }

    private fun build(elements: List<String>, edges: List<Triple<Int, Int, BondType>>, seed: Int): SceneHistory {
        val rnd = Random(seed)
        val atoms = elements.mapIndexed { i, e -> SceneAtom("$i", e, rnd.nextFloat() * 300 - 150, rnd.nextFloat() * 400 - 200, 1, 0, 1) }
        return edges.shuffled(rnd).fold(SceneHistory(SceneState(atoms))) { h, (a, b, t) ->
            SceneTidy.edit(h, listOf(SceneCommand.AddBond(SceneBond("$a-$b", "$a", "$b", t))), listOf("$a", "$b"), radius)
        }
    }

    private fun gap(a: SceneAtom, b: SceneAtom) = hypot(a.x - b.x, a.y - b.y) - radius(a.elementId) - radius(b.elementId)
    private fun angle(s: SceneState, a: String, mid: String, b: String): Double {
        val m = s.atom(mid)!!; val p = s.atom(a)!!; val q = s.atom(b)!!
        val dot = (p.x - m.x) * (q.x - m.x) + (p.y - m.y) * (q.y - m.y)
        return acos((dot / hypot(p.x - m.x, p.y - m.y) / hypot(q.x - m.x, q.y - m.y)).toDouble().coerceIn(-1.0, 1.0)) * 180 / PI
    }

    private fun problems(name: String, s: SceneState, tolerance: Float): List<String> = buildList {
        for (b in s.bonds) gap(s.atom(b.atomAId)!!, s.atom(b.atomBId)!!).let { if (abs(it - MoleculeShape.BOND_GAP) > tolerance) add("$name: bond ${b.id} gap $it") }
        for (a in s.atoms) for (c in s.atoms) if (a.id < c.id && s.bonds.none { setOf(it.atomAId, it.atomBId) == setOf(a.id, c.id) }) gap(a, c).let { if (it < 3f) add("$name: ${a.elementId}${a.id}/${c.elementId}${c.id} gap $it") }
    }

    @Test fun `every known molecule ends up tidy wherever its atoms start`() {
        val bad = content.molecules.flatMap { m ->
            (1..25).flatMap { seed ->
                val g = m.allowedBondGraph
                problems("${m.moleculeId}#$seed", build(g.nodes.map { it.elementId }, g.edges.map { Triple(it.from, it.to, it.type) }, seed).scene, 0.5f)
            }
        }
        assertEquals(emptyList(), bad)
    }

    @Test fun `angles are the ones in the textbook`() {
        val one = BondType.COVALENT_SINGLE
        for (seed in 1..25) {
            val water = build(listOf("O", "H", "H"), listOf(Triple(0, 1, one), Triple(0, 2, one)), seed).scene
            assertEquals(104.0, angle(water, "1", "0", "2"), 1.0)
            val co2 = build(listOf("C", "O", "O"), listOf(Triple(0, 1, BondType.COVALENT_DOUBLE), Triple(0, 2, BondType.COVALENT_DOUBLE)), seed).scene
            assertEquals(180.0, angle(co2, "1", "0", "2"), 1.0)
            val ammonia = build(listOf("N", "H", "H", "H"), (1..3).map { Triple(0, it, one) }, seed).scene
            assertEquals(120.0, angle(ammonia, "1", "0", "2"), 1.0)
            assertEquals(120.0, angle(ammonia, "2", "0", "3"), 1.0)
        }
    }

    /** Sandbox players can bond anything the rules allow, so shapes beyond the content files matter too. */
    @Test fun `chains, branches and rings don't tangle`() {
        val one = BondType.COVALENT_SINGLE
        fun alkane(n: Int): Pair<List<String>, List<Triple<Int, Int, BondType>>> {
            val elements = MutableList(n) { "C" }
            val edges = MutableList(n - 1) { Triple(it, it + 1, one) }
            for (c in 0 until n) repeat(if (n == 1) 4 else if (c == 0 || c == n - 1) 3 else 2) { elements += "H"; edges += Triple(c, elements.size - 1, one) }
            return elements to edges
        }
        fun ring(n: Int) = List(n) { "C" } to List(n) { Triple(it, (it + 1) % n, one) }
        val shapes = mapOf("propane" to alkane(3), "butane" to alkane(4), "hexane" to alkane(6), "ring3" to ring(3), "ring5" to ring(5), "ring6" to ring(6))
        val bad = shapes.flatMap { (name, s) -> (1..10).flatMap { seed -> problems("$name#$seed", build(s.first, s.second, seed).scene, 8f) } }
        assertEquals(emptyList(), bad)
    }

    @Test fun `nothing is left inside a molecule that forms around it`() {
        val bad = (1..200).flatMap { seed ->
            val rnd = Random(seed)
            val atoms = List(9) { SceneAtom("$it", listOf("O", "H", "H", "C", "Na")[it % 5], rnd.nextFloat() * 160 - 80, rnd.nextFloat() * 160 - 80, 1, 0, 1) }
            var h = SceneHistory(SceneState(atoms))
            for (b in listOf("1", "2")) h = SceneTidy.edit(h, listOf(SceneCommand.AddBond(SceneBond("0-$b", "0", b, BondType.COVALENT_SINGLE))), listOf("0", b), radius)
            problems("crowd#$seed", h.scene, 0.5f)
        }
        assertEquals(emptyList(), bad)
    }

    @Test fun `a bond and its moves are one undo step`() {
        val start = SceneHistory(SceneState(listOf(SceneAtom("o", "O", 0f, 0f, 8, 0, 8), SceneAtom("h", "H", 200f, 90f, 1, 0, 1), SceneAtom("x", "H", 100f, 45f, 1, 0, 1))))
        val h = SceneTidy.edit(start, listOf(SceneCommand.AddBond(SceneBond("b", "o", "h", BondType.COVALENT_SINGLE))), listOf("o", "h"), radius)
        assertEquals(1, h.undoStack.size)
        assertTrue(h.scene.atom("h")!!.x > h.scene.atom("o")!!.x, "keeps its side")
        assertEquals(emptyList(), problems("O-H + H", h.scene, 0.5f))
        assertEquals(start.scene, h.undo().scene)
        assertEquals(h.scene, h.undo().redo().scene)
    }

    @Test fun `dragging one atom carries its molecule and leaves others alone`() {
        val water = build(listOf("O", "H", "H"), listOf(Triple(0, 1, BondType.COVALENT_SINGLE), Triple(0, 2, BondType.COVALENT_SINGLE)), 3)
        val far = SceneAtom("far", "C", 900f, 900f, 6, 0, 6)
        val before = water.addAtom(far)
        val o = before.scene.atom("0")!!
        val after = SceneTidy.move(before, "0", o.x + 120f, o.y - 40f, radius)
        for (a in before.scene.atoms.filter { it.id != "far" }) {
            assertEquals(a.x + 120f, after.scene.atom(a.id)!!.x, 0.01f)
            assertEquals(a.y - 40f, after.scene.atom(a.id)!!.y, 0.01f)
        }
        assertEquals(far, after.scene.atom("far"))
        assertEquals(before.scene, after.undo().scene)
        // Dropped right on top of something: the other one makes way.
        val onTop = SceneTidy.move(before, "far", o.x, o.y, radius)
        assertEquals(o.x, onTop.scene.atom("far")!!.x, 0.01f)
        assertEquals(emptyList(), problems("dropped", onTop.scene, 0.5f))
    }
}
