package com.sparklab.feature.game

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sparklab.engine.content.ContentParser
import com.sparklab.engine.game.ReactionChamber
import com.sparklab.engine.model.AgeBand
import com.sparklab.engine.model.SceneBond
import com.sparklab.feature.game.reaction.ChamberActions
import com.sparklab.feature.game.reaction.ChamberBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** Touch and TalkBack in the reaction chamber, with the real "Conserve Atoms" content. English UI. */
@RunWith(AndroidJUnit4::class)
class ReactionChamberDeviceTest {
    @get:Rule val compose = createComposeRule()

    private val content by lazy {
        val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets
        ContentParser.parse(readFile = { name -> assets.open("data/$name").bufferedReader().use { it.readText() } })
    }
    private val chamber by lazy { ReactionChamber.forMission(content.missionById("c02_conserve_atoms")!!, content)!! }
    private var state by mutableStateOf(GameUiState(loading = false, reactionMode = true, isGuest = false))
    private var finished = false

    private fun id() = UUID.randomUUID().toString()
    private fun show() = compose.setContent {
        ChamberBody(
            state, chamber, content, brief = "Brief text",
            actions = ChamberActions(
                load = { m -> state = state.copy(history = chamber.load(state.history, m, ::id)) },
                spark = { state = state.copy(history = chamber.spark(state.history)) },
                planSwipe = { pending, a, b -> state.history.scene.let { chamber.planJoin(it.copy(bonds = it.bonds + pending), AgeBand.AGES_8_10, a, b) } },
                swipe = { bonds, _ -> state = state.copy(history = chamber.join(state.history, bonds)) },
                tapAtom = { atom ->
                    val from = state.selectedAtomId
                    val join = from?.let { chamber.planJoin(state.history.scene, AgeBand.AGES_8_10, it, atom) }
                    state = if (join is ReactionChamber.Join.NewBond) {
                        state.copy(selectedAtomId = null, history = chamber.join(state.history, listOf(SceneBond(id(), from, atom, join.type))))
                    } else state.copy(selectedAtomId = atom)
                },
                tapBond = { b -> state = state.copy(history = state.history.removeBond(b)) },
                finish = { finished = true },
            ),
            modifier = Modifier.fillMaxSize(),
        )
    }

    private fun load() {
        compose.onNodeWithText("Brief text").assertExists()
        repeat(2) { compose.onNodeWithContentDescription("Add Hydrogen Gas").performClick() }
        compose.onNodeWithContentDescription("Add Oxygen Gas").performClick()
        compose.waitForIdle()
    }

    private fun spark() {
        compose.onNodeWithContentDescription("Hold to spark").performTouchInput { down(center); advanceEventTime(1500) }
        compose.mainClock.advanceTimeBy(1500)
        compose.waitForIdle()
        // The button is gone by now, so the finger lifts from wherever it was.
        compose.onRoot().performTouchInput { up() }
        compose.waitForIdle()
        assertTrue(chamber.isSparked(state.history.scene))
    }

    /** On-screen centres of the loose atoms of [element]. */
    private fun loose(element: String): List<Offset> = compose
        .onAllNodes(SemanticsMatcher("loose $element") { n -> n.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }.any { it.startsWith("$element atom.") && it.endsWith(" 0 bonds.") } })
        .fetchSemanticsNodes().map { it.boundsInRoot.center }

    private fun swipeWater() {
        val o = loose("Oxygen").first()
        val (h1, h2) = loose("Hydrogen").sortedBy { (it - o).getDistance() }
        compose.onRoot().performTouchInput {
            down(h1)
            for ((a, b) in listOf(h1 to o, o to h2)) for (i in 1..8) moveTo(a + (b - a) * (i / 8f))
            up()
        }
        compose.waitForIdle()
    }

    @Test fun loadHoldAndSwipeWinsTheMission() {
        show()
        load()
        spark()
        swipeWater()
        assertEquals(1, chamber.made(state.history.scene).size)
        compose.onNodeWithText("1 of 2 made", useUnmergedTree = true).assertExists()
        swipeWater()
        compose.onNodeWithText("6 atoms in, 6 atoms out", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Continue").performClick()
        assertTrue(finished)
    }

    @Test fun tappingAnOutlineLoadsThatMolecule() {
        show()
        // Rows of outlines: H2, H2, O2. The lowest row is the oxygen.
        compose.onNodeWithContentDescription("In: H 0, O 0. Out: H 0, O 0.").assertExists()
        val add = compose.onNodeWithContentDescription("Add Oxygen Gas").fetchSemanticsNode().boundsInRoot
        val x = compose.onRoot().fetchSemanticsNode().size.width / 2f
        // Walk up from the cards until something loads (sizes differ per device).
        var y = add.top - 20f
        while (state.history.scene.atoms.isEmpty() && y > 0f) {
            compose.onRoot().performTouchInput { click(Offset(x - 60f, y)) }
            compose.waitForIdle()
            y -= 20f
        }
        assertEquals(mapOf("oxygen_gas" to 1), chamber.loaded(state.history.scene))
        compose.onNodeWithContentDescription("In: H 0, O 2. Out: H 0, O 0.").assertExists()
    }

    @Test fun tappingABondBreaksIt() {
        show()
        load()
        spark()
        swipeWater()
        assertEquals(2, chamber.live(state.history.scene).bonds.size)
        // Tap between the rims of the oxygen and one of its hydrogens.
        fun joined(prefix: String) = compose
            .onAllNodes(SemanticsMatcher(prefix) { n -> n.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }.any { it.startsWith("$prefix atom.") && !it.endsWith(" 0 bonds.") } })
            .fetchSemanticsNodes().first().boundsInRoot
        val o = joined("Oxygen")
        val h = joined("Hydrogen")
        val along = h.center - o.center
        val middle = (o.width / 2 + along.getDistance() - h.width / 2) / 2
        compose.onRoot().performTouchInput { click(o.center + along * (middle / along.getDistance())) }
        compose.waitForIdle()
        assertEquals(1, chamber.live(state.history.scene).bonds.size)
    }

    @Test fun lettingGoEarlyDoesNotSpark() {
        show()
        load()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Hold to spark").performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(400)
        compose.onNodeWithContentDescription("Hold to spark").performTouchInput { up() }
        compose.mainClock.advanceTimeBy(3000)
        assertFalse(chamber.isSparked(state.history.scene))
    }

    @Test fun talkBackCanSparkAndJoinWithoutGestures() {
        show()
        load()
        compose.onNodeWithContentDescription("Hold to spark").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        fun doubleTap(element: String) = compose
            .onAllNodes(SemanticsMatcher(element) { n -> n.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }.any { it.startsWith("$element atom.") && it.endsWith(" 0 bonds.") } })[0]
            .performSemanticsAction(SemanticsActions.OnClick)
        doubleTap("Hydrogen")
        doubleTap("Oxygen")
        compose.waitForIdle()
        assertEquals(1, chamber.live(state.history.scene).bonds.size)
    }
}
