package com.sparklab.engine.content

import com.sparklab.engine.game.ChamberLayout
import com.sparklab.engine.game.MissionValidator
import com.sparklab.engine.game.ReactionChamber
import com.sparklab.engine.game.ReactionChamber.Join
import com.sparklab.engine.game.SceneHistory
import com.sparklab.engine.model.AgeBand
import com.sparklab.engine.model.Mission
import com.sparklab.engine.model.MissionObjectiveType
import com.sparklab.engine.model.ReactionSide
import com.sparklab.engine.model.SceneBond
import com.sparklab.engine.model.SceneState
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Plays every real reaction mission through the chamber, the way the UI does. */
class ReactionChamberTest {
    private val content by lazy {
        val dir = File(System.getProperty("sparklab.webDataDir") ?: error("run via Gradle"))
        ContentParser.parse(readFile = { dir.resolve(it).readText() })
    }
    private val missions by lazy { content.missions.filter { it.objectiveType == MissionObjectiveType.RUN_REACTION } }
    private var next = 0
    private val newId = { "id${next++}" }

    private fun chamber(m: Mission) = assertNotNull(ReactionChamber.forMission(m, content), m.missionId)

    private fun loadAll(c: ReactionChamber): SceneHistory =
        c.reaction.reactants.fold(SceneHistory()) { h, r -> (1..r.coefficient).fold(h) { hh, _ -> c.load(hh, r.moleculeId, newId) } }

    /** One swipe over the given atoms. */
    private fun swipe(c: ReactionChamber, h: SceneHistory, path: List<String>, age: AgeBand = AgeBand.AGES_11_14): SceneHistory {
        val bonds = mutableListOf<SceneBond>()
        path.zipWithNext { a, b ->
            when (val j = c.planJoin(h.scene.copy(bonds = h.scene.bonds + bonds), age, a, b)) {
                is Join.NewBond -> bonds += SceneBond(newId(), a, b, j.type)
                Join.Passed -> Unit
                is Join.Refused -> error("refused ${path}: ${j.explanation}")
            }
        }
        return c.join(h, bonds)
    }

    /** The swipe the instruction line describes, over the atoms the hint lights up. */
    private fun makeNext(c: ReactionChamber, h: SceneHistory, age: AgeBand): SceneHistory {
        val target = assertNotNull(c.nextProduct(h.scene))
        val byElement = c.atomsFor(h.scene, target).groupBy { id -> h.scene.atom(id)!!.elementId }.mapValues { it.value.toMutableList() }
        val nodes = target.allowedBondGraph.nodes.map { byElement.getValue(it.elementId).removeAt(0) }
        return swipe(c, h, ReactionChamber.swipeOrder(target).map { nodes[it] }, age)
    }

    @Test fun `every reaction mission can be won, for both age bands`() {
        assertEquals(10, missions.size)
        for (m in missions) for (age in AgeBand.entries) {
            val c = chamber(m)
            var h = c.spark(loadAll(c))
            assertTrue(c.isSparked(h.scene), m.missionId)
            assertFalse(MissionValidator.check(m, h.scene, content).passed, "${m.missionId} loose atoms must not pass")
            repeat(c.reaction.products.sumOf { it.coefficient }) {
                assertFalse(c.isComplete(h.scene))
                h = makeNext(c, h, age)
            }
            assertTrue(c.isComplete(h.scene), "${m.missionId} $age")
            assertTrue(MissionValidator.check(m, h.scene, content).passed, "${m.missionId} $age")
        }
    }

    @Test fun `loading stops at the recipe and the spark waits for all of it`() {
        val c = chamber(content.missionById("c02_conserve_atoms")!!)
        var h = c.load(SceneHistory(), "hydrogen_gas", newId)
        assertEquals(h, c.spark(h))
        h = c.load(c.load(h, "hydrogen_gas", newId), "hydrogen_gas", newId)
        assertEquals(mapOf("hydrogen_gas" to 2), c.loaded(h.scene))
        assertEquals(h, c.load(h, "water", newId))
        h = c.load(h, "oxygen_gas", newId)
        assertTrue(c.isLoaded(h.scene))
    }

    @Test fun `molecules land on their outlines and never shift while loading`() {
        val radius = { e: String -> if (content.elementBySymbol(e)!!.period == 1) 25f else 30f }
        for (m in missions) {
            val c = chamber(m)
            fun spots(h: SceneHistory) = c.recipe(h.scene).let { r ->
                assertEquals(r.scene.atoms.map { it.id }.toSet(), r.slots.keys)
                val at = ChamberLayout.place(r.scene, false, 366f, 480f, 80f, radius)
                r.scene.atoms.map { it.elementId to at.getValue(it.id) }
            }
            val outlines = spots(SceneHistory())
            assertEquals(c.reaction.conservationSignature.values.sum(), outlines.size, m.missionId)
            var h = SceneHistory()
            // Last ingredient first: the order of tapping must not matter.
            for (r in c.reaction.reactants.reversed()) repeat(r.coefficient) {
                h = c.load(h, r.moleculeId, newId)
                assertEquals(outlines, spots(h), m.missionId)
            }
            assertEquals(c.live(h.scene).atoms.map { it.id }.toSet(), c.recipe(h.scene).scene.atoms.map { it.id }.toSet())
        }
    }

    @Test fun `each step is one undo and the spark can be undone`() {
        val c = chamber(content.missionById("c02_conserve_atoms")!!)
        val loaded = loadAll(c)
        assertEquals(3, loaded.undoStack.size)
        val sparked = c.spark(loaded)
        val joined = makeNext(c, sparked, AgeBand.AGES_8_10)
        assertEquals(1, c.made(joined.scene).size)
        assertEquals(sparked.scene, joined.undo().scene)
        assertEquals(loaded.scene, joined.undo().undo().scene)
        assertEquals(joined.scene, joined.undo().undo().redo().redo().scene)
    }

    @Test fun `only the rebuilt copies show after the spark`() {
        val c = chamber(content.missionById("c07_methane_combustion")!!)
        val h = c.spark(loadAll(c))
        val live = c.live(h.scene)
        assertEquals(9, live.atoms.size)
        assertTrue(live.bonds.isEmpty())
        assertTrue(live.atoms.all { it.side == ReactionSide.PRODUCTS })
        assertEquals(h.scene.atoms.filter { it.side == ReactionSide.REACTANTS }.map { it.id }.toSet(), live.atoms.map { ReactionChamber.identity(it.id) }.toSet())
    }

    @Test fun `a wrong pair is a dead end, a half-built product is not`() {
        val c = chamber(content.missionById("c02_conserve_atoms")!!)
        val h = c.spark(loadAll(c))
        val hs = c.live(h.scene).atoms.filter { it.elementId == "H" }.map { it.id }
        val o = c.live(h.scene).atoms.first { it.elementId == "O" }.id
        assertTrue(c.isDeadEnd(swipe(c, h, listOf(hs[0], hs[1])).scene, hs[0]))
        assertFalse(c.isDeadEnd(swipe(c, h, listOf(hs[0], o)).scene, o))
        assertFalse(c.isDeadEnd(swipe(c, h, listOf(hs[0], o, hs[1])).scene, o))
        assertIs<Join.Refused>(c.planJoin(swipe(c, h, listOf(hs[0], hs[1])).scene, AgeBand.AGES_8_10, hs[0], o))
    }

    @Test fun `a planned bond says whether it leads to a product`() {
        val c = chamber(content.missionById("c07_methane_combustion")!!)
        val h = c.spark(loadAll(c))
        val byElement = c.live(h.scene).atoms.groupBy({ it.elementId }, { it.id })
        fun fits(a: String, b: String) = assertIs<Join.NewBond>(c.planJoin(h.scene, AgeBand.AGES_11_14, a, b)).fits
        val (o1, o2) = byElement.getValue("O")
        assertFalse(fits(o1, o2), "O=O is what we started with")
        assertTrue(fits(o1, byElement.getValue("C").single()))
        assertTrue(fits(o1, byElement.getValue("H").first()))
        assertFalse(fits(byElement.getValue("C").single(), byElement.getValue("H").first()), "C-H is only in methane")
    }

    @Test fun `saves survive a round trip and pre-chamber saves are rejected`() {
        val c = chamber(content.missionById("c02_conserve_atoms")!!)
        val h = makeNext(c, c.spark(loadAll(c)), AgeBand.AGES_8_10)
        val back = Json.decodeFromString(SceneHistory.serializer(), Json.encodeToString(SceneHistory.serializer(), h))
        assertEquals(h, back)
        assertTrue(c.accepts(back.scene))
        assertTrue(c.accepts(c.load(SceneHistory(), "hydrogen_gas", newId).scene))
        // Old split-screen scenes: a loose atom on the left; atoms placed by hand on the right.
        val a = h.scene.atoms.first().copy(id = "old")
        assertFalse(c.accepts(SceneState(listOf(a))))
        assertFalse(c.accepts(SceneState(listOf(a.copy(side = ReactionSide.PRODUCTS)))))
    }

    @Test fun `swipe orders read naturally`() {
        fun order(id: String) = content.moleculeById(id)!!.let { m -> ReactionChamber.swipeOrder(m).map { m.allowedBondGraph.nodes[it].elementId } }
        assertEquals(listOf("H", "O", "H"), order("water"))
        assertEquals(listOf("O", "C", "O"), order("carbon_dioxide"))
        assertEquals(listOf("H", "N", "H", "N", "H"), order("ammonia"))
        assertEquals(listOf("H", "H"), order("hydrogen_gas"))
    }

    @Test fun `formulas come from the equation without the count`() {
        val c = chamber(content.missionById("c08_ammonia_formation")!!)
        assertEquals(listOf("N₂", "H₂", "NH₃"), listOf("nitrogen_gas", "hydrogen_gas", "ammonia").map(c::formula))
    }

    @Test fun `equation parts line up with the recipe`() {
        for (r in content.reactions) {
            val (left, right) = ReactionChamber.equationParts(r)
            for ((parts, side) in listOf(left to r.reactants, right to r.products)) {
                assertEquals(side.size, parts.size, r.reactionId)
                parts.zip(side) { text, rp -> assertEquals(rp.coefficient, text.takeWhile { it in '0'..'9' }.toIntOrNull() ?: 1, r.reactionId) }
            }
        }
    }

    @Test fun `atoms never overlap or leave the chamber at any step`() {
        // Period-scaled radii as drawn by SceneRenderer.
        val radius = { e: String -> when (content.elementBySymbol(e)!!.period) { 1 -> 25f; 2 -> 29f; else -> 34f } }
        val problems = mutableListOf<String>()
        val top = 94f
        for ((w, h) in listOf(336f to 460f, 366f to 520f, 420f to 390f, 700f to 460f)) for (m in missions) {
            val c = chamber(m)
            val steps = mutableListOf(loadAll(c))
            steps += c.spark(steps.last())
            while (!c.isComplete(steps.last().scene)) steps += makeNext(c, steps.last(), AgeBand.AGES_11_14)
            steps.forEachIndexed { n, step ->
                val live = c.live(step.scene)
                val at = ChamberLayout.place(live, c.isSparked(step.scene) && !c.isComplete(step.scene), w, h, top, radius)
                for (a in live.atoms) {
                    val p = at.getValue(a.id); val r = radius(a.elementId)
                    if (p.x - r < 0 || p.x + r > w || p.y - r < top - 4 || p.y + r > h) problems += "${m.missionId}@$n ${w}x$h: ${a.elementId} outside $p"
                    for (b in live.atoms) if (a.id < b.id) at.getValue(b.id).let { q ->
                        val gap = hypot(p.x - q.x, p.y - q.y) - r - radius(b.elementId)
                        if (gap < 2f) problems += "${m.missionId}@$n ${w}x$h: ${a.elementId}/${b.elementId} gap $gap"
                    }
                }
            }
        }
        assertEquals(emptyList(), problems)
    }
}
