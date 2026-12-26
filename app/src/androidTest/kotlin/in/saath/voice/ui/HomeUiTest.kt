package `in`.saath.voice.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import `in`.saath.voice.R
import `in`.saath.voice.backend.BackendState
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.language.Language
import androidx.compose.ui.res.stringResource
import org.junit.Assert.assertEquals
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

    private fun button(id: Int) = compose.onNode(hasText(label(id)) and hasClickAction())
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
        compose.onAllNodesWithText(label(R.string.home_speak), useUnmergedTree = true).assertCountEquals(1)
    }

    @Test fun onePrimaryActionAndTwoRoutesInBothStates() {
        show(HomeDirectory.Empty)
        checkControls()
        val viewport = compose.onNode(hasScrollAction()).getUnclippedBoundsInRoot()
        val shallow = viewport.right - viewport.left >= 540.dp && viewport.bottom - viewport.top < 280.dp
        val minimum = if (shallow) 136.dp else 160.dp
        button(R.string.home_first_add).performScrollTo().assertWidthIsAtLeast(minimum)
            .assertHeightIsAtLeast(minimum).performClick()
        button(R.string.home_speak).performScrollTo().performClick()
        compose.runOnIdle { state.value = state.value.copy(directory = HomeDirectory.Saved) }
        checkControls()
        compose.onNodeWithText(label(R.string.home_question))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        button(R.string.home_speak).performScrollTo().assertWidthIsAtLeast(minimum)
            .assertHeightIsAtLeast(minimum).performClick()
        button(R.string.btn_find_contact).performScrollTo().performClick()
        button(R.string.home_add).performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf(HomeEvent.Add, HomeEvent.Speak, HomeEvent.Speak, HomeEvent.Find, HomeEvent.Add), events)
        }
    }

    @Test fun loadingAndFailureDoNotClaimTheDirectoryIsEmpty() {
        show(HomeDirectory.Loading)
        compose.onNodeWithText(label(R.string.ui_loading)).assertExists()
        button(R.string.home_first_add).assertDoesNotExist()
        compose.runOnIdle { state.value = state.value.copy(directory = HomeDirectory.Failed) }
        compose.onNodeWithText(label(R.string.home_empty)).assertDoesNotExist()
        compose.onNodeWithText(label(R.string.load_failed)).performScrollTo().assertIsDisplayed()
        button(R.string.btn_find_contact).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(HomeEvent.Find), events) }
    }

    @Test fun guidanceAppearsOnlyWhileListeningAndPausedSpeechLeadsToSettings() {
        show(HomeDirectory.Saved)
        compose.onNodeWithText(label(R.string.voice_provider_android)).assertDoesNotExist()
        compose.onNodeWithText(label(R.string.listening_hint)).assertDoesNotExist()
        compose.runOnIdle { state.value = state.value.copy(voice = VoicePanel.Listening) }
        compose.onNodeWithText(label(R.string.listening_hint)).assertIsDisplayed()
        button(R.string.voice_stop_label).performClick()
        compose.runOnIdle {
            state.value = state.value.copy(voice = null, backend = BackendState(provider = "saaras", connected = true))
        }
        compose.onNodeWithText(label(R.string.listening_hint)).assertDoesNotExist()
        compose.onNodeWithText(label(R.string.voice_provider_sarvam)).assertDoesNotExist()
        button(R.string.home_paused).assertDoesNotExist()
        compose.runOnIdle { state.value = state.value.copy(backend = BackendState(provider = "saaras")) }
        button(R.string.home_paused).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(HomeEvent.Stop, HomeEvent.Settings), events) }
    }
}
