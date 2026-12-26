package `in`.saath.voice.ui

import android.animation.ValueAnimator
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import `in`.saath.voice.R
import `in`.saath.voice.backend.BackendState
import `in`.saath.voice.language.Language
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeUiTest {
    @get:Rule val compose = createComposeRule()
    private val state = mutableStateOf(HomeState(Language.HINDI, BackendState()))
    private val events = mutableListOf<HomeEvent>()

    private fun label(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)
    private fun show(directory: HomeDirectory) {
        state.value = state.value.copy(directory = directory)
        compose.setContent { SaathTheme { HomeScreen(state.value, { events.add(it) }) } }
    }

    private fun button(id: Int) = compose.onNode((hasText(label(id)) or hasContentDescription(label(id))) and hasClickAction())
    private fun checkControls() {
        val buttons = compose.onAllNodes(hasClickAction())
        buttons.assertCountEquals(5)
        repeat(5) {
            buttons[it].performScrollTo().assertIsDisplayed().assertIsEnabled()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
                .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        }
        compose.onNodeWithContentDescription(label(R.string.btn_language))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, label(R.string.language_hi)))
        compose.onAllNodesWithContentDescription(label(R.string.home_speak)).assertCountEquals(1)
    }

    @Test fun onePrimaryActionAndTwoRoutesInBothStates() {
        show(HomeDirectory.Empty)
        checkControls()
        val viewport = compose.onNode(hasScrollAction()).getUnclippedBoundsInRoot()
        val minimum = if (viewport.bottom - viewport.top < 440.dp) 108.dp else 132.dp
        button(R.string.btn_add_person).performScrollTo().assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp).performClick()
        val mic = button(R.string.home_speak).performScrollTo()
        mic.assertWidthIsAtLeast(minimum).assertHeightIsAtLeast(minimum)
        val before = mic.getUnclippedBoundsInRoot()
        mic.performClick()
        compose.runOnIdle { state.value = state.value.copy(directory = HomeDirectory.Saved) }
        checkControls()
        compose.onNodeWithContentDescription(label(R.string.app_name))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        assertEquals(before, button(R.string.home_speak).getUnclippedBoundsInRoot())
        button(R.string.home_speak).performScrollTo().assertWidthIsAtLeast(minimum)
            .assertHeightIsAtLeast(minimum).performClick()
        button(R.string.btn_find_contact).performScrollTo().performClick()
        button(R.string.btn_add_person).performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf(HomeEvent.Add, HomeEvent.Speak, HomeEvent.Speak, HomeEvent.Find, HomeEvent.Add), events)
        }
    }

    @Test fun loadingAndFailureDoNotClaimTheDirectoryIsEmpty() {
        show(HomeDirectory.Loading)
        button(R.string.btn_find_contact)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, label(R.string.ui_loading)))
        button(R.string.home_speak).assertIsEnabled()
        compose.runOnIdle { state.value = state.value.copy(directory = HomeDirectory.Failed) }
        button(R.string.btn_find_contact).assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        compose.onNodeWithText(label(R.string.load_failed)).performScrollTo().assertIsDisplayed()
        button(R.string.btn_find_contact).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(HomeEvent.Find), events) }
    }

    @Test fun waveformRespondsToLevelAndSettlesBackToRest() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        // Start the infinite transition with a manual clock. Auto-advance
        // cancels infinite transitions when waiting for the first idle frame.
        compose.mainClock.autoAdvance = false
        val level = mutableStateOf(0f)
        compose.setContent {
            SaathTheme {
                VoiceWave(Modifier.size(260.dp, 128.dp).testTag("wave"), inputLevel = { level.value })
            }
        }
        fun greenArea(input: Float): Int {
            level.value = input
            repeat(15) {
                compose.mainClock.advanceTimeBy(80)
                compose.waitForIdle()
            }
            val pixels = compose.onNodeWithTag("wave").captureToImage().toPixelMap()
            var area = 0
            for (y in 0 until pixels.height step 3) {
                for (x in 0 until pixels.width step 3) {
                    val color = pixels[x, y]
                    if (color.green - color.red > .25f) area++
                }
            }
            return area
        }
        val quiet = greenArea(0f)
        val loud = greenArea(.9f)
        val settled = greenArea(0f)
        assertTrue("The resting wave should be visible", quiet > 0)
        assertTrue("Louder input should expand the wave ($quiet to $loud)", loud > quiet * 2)
        assertTrue("The wave should release after speech ($loud to $settled)", settled in 1 until loud / 2)
    }

    @Test fun guidanceAppearsOnlyWhileListeningAndPausedSpeechLeadsToSettings() {
        show(HomeDirectory.Saved)
        compose.onNodeWithText(label(R.string.voice_provider_android)).assertDoesNotExist()
        compose.onNodeWithText(label(R.string.listening_hint)).assertDoesNotExist()
        compose.runOnIdle { state.value = state.value.copy(voice = VoicePanel.Listening) }
        compose.onNodeWithText(label(R.string.voice_state_listening)).assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, label(R.string.listening_hint)))
        button(R.string.home_speak).assertDoesNotExist()
        button(R.string.btn_find_contact).assertIsDisplayed().performClick()
        button(R.string.voice_stop_label).performClick()
        compose.runOnIdle {
            state.value = state.value.copy(voice = null, backend = BackendState(provider = "saaras", connected = true))
        }
        compose.onNodeWithText(label(R.string.listening_hint)).assertDoesNotExist()
        compose.onNodeWithText(label(R.string.voice_provider_sarvam)).assertDoesNotExist()
        button(R.string.home_paused).assertDoesNotExist()
        compose.runOnIdle { state.value = state.value.copy(backend = BackendState(provider = "saaras")) }
        button(R.string.home_paused).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(HomeEvent.Find, HomeEvent.Stop, HomeEvent.Settings), events) }
    }
}
