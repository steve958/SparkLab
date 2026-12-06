package com.sparklab.feature.game

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.IntSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sparklab.engine.model.Block
import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.Element
import com.sparklab.engine.model.ElementCategory
import com.sparklab.engine.model.MatterState
import com.sparklab.engine.model.SceneAtom
import com.sparklab.engine.model.SceneBond
import com.sparklab.engine.model.SceneState
import com.sparklab.feature.game.scene.AtomAccessibilityLayer
import com.sparklab.feature.game.scene.SceneViewState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Device tests for the game screen pieces that a JVM test can't cover:
 * TalkBack semantics, touch pass-through and dialogs. Run on an emulator or
 * phone with `./gradlew :feature-game:connectedDebugAndroidTest` (English UI).
 */
@RunWith(AndroidJUnit4::class)
class GameUiDeviceTest {
    @get:Rule val compose = createComposeRule()

    private fun element(z: Int, symbol: String, name: String, period: Int) = Element(
        atomicNumber = z, symbol = symbol, name = name, group = 1, period = period, block = Block.S,
        category = ElementCategory.NONMETAL, standardAtomicWeight = z * 2.0, stateAtStp = MatterState.GAS,
        shellOccupancy = listOf(z), valenceElectronsMainGroup = 1, commonOxidationStates = listOf(1),
        colorToken = "#3b82f6", unlockWorld = "foundations", factCardKey = "", sourceRef = "",
    )

    private val elements = mapOf("O" to element(8, "O", "Oxygen", 2), "H" to element(1, "H", "Hydrogen", 1))

    private fun atom(id: String, el: String, x: Float, y: Float) =
        SceneAtom(id = id, elementId = el, x = x, y = y, protons = 1, neutrons = 0, electrons = 1)

    private val scene = SceneState(
        atoms = listOf(atom("o", "O", 0f, 0f), atom("h1", "H", 60f, 0f), atom("h2", "H", -200f, 100f)),
        bonds = listOf(SceneBond("b", "o", "h1", BondType.COVALENT_SINGLE)),
    )

    private val log = mutableListOf<String>()

    private fun showLayer(selected: String? = null) {
        val view = SceneViewState().apply { size = IntSize(1000, 1400) }
        compose.setContent {
            Box(Modifier.fillMaxSize()) {
                AtomAccessibilityLayer(
                    scene = scene,
                    elementFor = elements::get,
                    view = view,
                    selectedAtomId = selected,
                    onTap = { log += "tap:$it" },
                    onBondNearest = { log += "bond:$it" },
                    onNudge = { id, dx, dy -> log += "nudge:$id:${dx.toInt()}:${dy.toInt()}" },
                    onDelete = { log += "delete:$it" },
                    nudgeStep = 10f,
                )
            }
        }
    }

    private fun customAction(node: String, label: String) {
        val actions = compose.onNodeWithContentDescription(node)
            .fetchSemanticsNode().config[SemanticsActions.CustomActions]
        val action = actions.single { it.label == label }
        compose.runOnIdle { action.action() }
    }

    @Test fun everyAtomGetsANodeWithTheWebLabelAndCorrectPlural() {
        showLayer()
        compose.onNodeWithContentDescription("Oxygen atom. Position 0, 0. 1 bond.").assertExists()
        compose.onNodeWithContentDescription("Hydrogen atom. Position 60, 0. 1 bond.").assertExists()
        compose.onNodeWithContentDescription("Hydrogen atom. Position -200, 100. 0 bonds.").assertExists()
    }

    @Test fun selectedAtomIsMarkedSelected() {
        showLayer(selected = "o")
        compose.onNodeWithContentDescription("Oxygen atom. Position 0, 0. 1 bond.")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
        compose.onNodeWithContentDescription("Hydrogen atom. Position -200, 100. 0 bonds.")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false))
    }

    @Test fun doubleTapActsLikeATap() {
        showLayer()
        compose.onNodeWithContentDescription("Hydrogen atom. Position -200, 100. 0 bonds.")
            .performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("tap:h2"), log)
    }

    @Test fun actionsMenuBondsMovesAndDeletes() {
        showLayer()
        val o = "Oxygen atom. Position 0, 0. 1 bond."
        customAction(o, "Bond to the nearest atom")
        customAction(o, "Move up")
        customAction(o, "Move down")
        customAction(o, "Move left")
        customAction(o, "Move right")
        customAction(o, "Delete")
        assertEquals(
            listOf("bond:o", "nudge:o:0:-10", "nudge:o:0:10", "nudge:o:-10:0", "nudge:o:10:0", "delete:o"),
            log,
        )
    }

    @Test fun zoomTutorialDismissButtonWorks() {
        var dismissed = false
        compose.setContent { ZoomTutorialCard(onDismiss = { dismissed = true }) }
        compose.onNodeWithText("Zoom in").assertExists()
        compose.onNodeWithContentDescription("Dismiss tutorial").performClick()
        assertTrue(dismissed)
    }

    @Test fun confettiOverTheCardLetsTapsThrough() {
        var clicked = false
        compose.setContent {
            Box(Modifier.fillMaxSize()) {
                Button(onClick = { clicked = true }) { Text("Next mission") }
                MissionConfetti(Modifier.fillMaxSize())
            }
        }
        compose.onNodeWithText("Next mission").performClick()
        assertTrue(clicked)
    }
}
