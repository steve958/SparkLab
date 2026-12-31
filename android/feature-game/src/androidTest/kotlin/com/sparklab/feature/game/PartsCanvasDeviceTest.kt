package com.sparklab.feature.game

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sparklab.engine.model.SceneAtom
import com.sparklab.engine.model.SceneState
import com.sparklab.feature.game.parts.PartsCanvas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Sliding and zooming on the bench of the advanced missions. English UI. */
@RunWith(AndroidJUnit4::class)
class PartsCanvasDeviceTest {
    @get:Rule val compose = createComposeRule()

    private val carbon = SceneAtom("c", "C", 0f, 0f, 6, 0, 6)
    private val oxygen = SceneAtom("o", "O", 0f, 0f, 8, 0, 8)
    private var joined by mutableStateOf<Pair<String, String>?>(null)

    private fun show() = compose.setContent {
        PartsCanvas(
            SceneState(listOf(carbon, oxygen)), elementFor = { null }, selectedAtomId = null, selectedBondId = null,
            onJoin = { a, b -> joined = a to b }, onAtomTap = {}, onBondTap = {}, onBackgroundTap = {}, modifier = Modifier.fillMaxSize(),
        )
    }

    /** Where TalkBack and the finger find the atom. */
    private fun centre(label: String): Offset {
        val b = compose.onNodeWithContentDescription(label).getBoundsInRoot()
        return with(compose.density) { Offset((b.left + b.right).toPx() / 2, (b.top + b.bottom).toPx() / 2) }
    }

    private fun slide(from: String, to: String) {
        val a = centre(from)
        val b = centre(to)
        compose.onRoot().performTouchInput { swipe(a, b, 300) }
        compose.waitForIdle()
    }

    @Test fun slidingJoinsTwoAtoms() {
        show()
        slide("CH₄, bonds: 0", "H₂O, bonds: 0")
        assertEquals("c" to "o", joined)
    }

    @Test fun joiningStillWorksZoomedInAndTheButtonShowsEverythingAgain() {
        show()
        val before = centre("H₂O, bonds: 0") - centre("CH₄, bonds: 0")
        compose.onRoot().performTouchInput {
            pinch(center - Offset(60f, 0f), center - Offset(110f, 0f), center + Offset(60f, 0f), center + Offset(110f, 0f), 300)
        }
        compose.waitForIdle()
        val zoomed = centre("H₂O, bonds: 0") - centre("CH₄, bonds: 0")
        assertTrue("$before became $zoomed", zoomed.x > before.x * 1.3f)
        assertEquals("a pinch must not join anything", null, joined)
        slide("H₂O, bonds: 0", "CH₄, bonds: 0")
        assertEquals("o" to "c", joined)
        compose.onNodeWithContentDescription("Show everything").performClick()
        compose.waitForIdle()
        assertEquals(before.x, (centre("H₂O, bonds: 0") - centre("CH₄, bonds: 0")).x, 2f)
    }
}
