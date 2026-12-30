package com.sparklab.feature.game

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sparklab.engine.game.SceneCommand
import com.sparklab.engine.game.SceneHistory
import com.sparklab.engine.game.SceneTidy
import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.SceneAtom
import com.sparklab.engine.model.SceneBond
import com.sparklab.engine.model.SceneState
import com.sparklab.feature.game.scene.SceneCanvas
import com.sparklab.feature.game.scene.SceneDecorations
import com.sparklab.feature.game.scene.SceneRenderer
import com.sparklab.feature.game.scene.SceneViewState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** In a tidy (compact) molecule, atoms and the bond between them must both be reachable by touch. */
@RunWith(AndroidJUnit4::class)
class SceneCanvasDeviceTest {
    @get:Rule val compose = createComposeRule()

    private val view = SceneViewState()
    private val log = mutableListOf<String>()
    private val scene: SceneState = SceneTidy.edit(
        SceneHistory(SceneState(listOf(SceneAtom("a", "C", -80f, 0f, 6, 0, 6), SceneAtom("b", "C", 90f, 30f, 6, 0, 6)))),
        listOf(SceneCommand.AddBond(SceneBond("bond", "a", "b", BondType.COVALENT_SINGLE))), listOf("a", "b"),
    ) { SceneRenderer.atomRadius(null) }.scene

    private fun show() {
        compose.setContent {
            SceneCanvas(
                scene = scene, elementFor = { null }, bondRules = emptyList(), view = view, decorations = SceneDecorations(),
                onAtomTap = { log += "atom:$it" },
                onAtomMoved = { id, _, _ -> log += "moved:$id" },
                onBondTap = { log += "bond:$it" },
                onAtomLongPress = { id, _ -> log += "hold-atom:$id" },
                onBondLongPress = { id, _ -> log += "hold-bond:$id" },
                onBackgroundTap = { log += "background" },
                modifier = Modifier.fillMaxSize(),
            )
        }
        compose.waitForIdle()
    }

    private fun on(id: String) = scene.atom(id)!!.let { view.sceneToScreen(Offset(it.x, it.y), compose.density.density) }

    @Test fun tapsReachBothAtomsAndTheBondBetweenThem() {
        show()
        compose.onRoot().performTouchInput { click(on("a")); advanceEventTime(500); click(on("b")); advanceEventTime(500); click((on("a") + on("b")) / 2f) }
        compose.waitForIdle()
        assertEquals(listOf("atom:a", "atom:b", "bond:bond"), log)
    }

    @Test fun holdingTheBondOpensTheBondMenu() {
        show()
        compose.onRoot().performTouchInput { longClick((on("a") + on("b")) / 2f, 900) }
        compose.waitForIdle()
        assertEquals(listOf("hold-bond:bond"), log)
    }

    @Test fun draggingFromTheBondMovesTheMolecule() {
        show()
        val middle = (on("a") + on("b")) / 2f
        compose.onRoot().performTouchInput { swipe(middle, middle + Offset(0f, 300f), 300) }
        compose.waitForIdle()
        assertEquals(1, log.size)
        assertEquals("moved", log.single().substringBefore(':'))
    }
}
