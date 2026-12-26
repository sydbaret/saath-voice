package `in`.saath.voice.ui

import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.core.app.ActivityOptionsCompat
import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import `in`.saath.voice.R
import `in`.saath.voice.accessibility.WhatsAppNavigation
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.command.CommandType
import `in`.saath.voice.domain.interaction.ConfirmedNavigation
import `in`.saath.voice.domain.interaction.ContactChoice
import `in`.saath.voice.domain.interaction.NavigationResult
import `in`.saath.voice.domain.interaction.PromptOptions
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlinx.coroutines.CompletableDeferred

@RunWith(AndroidJUnit4::class)
class ConversationUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun failedConfirmationDoesNotAskForSpeechAndKeepsBothDecisionsReachable() {
        val events = mutableListOf<HomeEvent>()
        lateinit var revise: String
        lateinit var touchOnly: String
        lateinit var open: String
        lateinit var stop: String
        val panel = VoicePanel.Confirm("Synthetic Person", tapReason = "Offline",
            options = PromptOptions(revision = 41, number = "+12025550123"))
        compose.setContent {
            revise = stringResource(R.string.revise_request)
            touchOnly = stringResource(R.string.voice_touch_only)
            open = stringResource(R.string.open_whatsapp)
            stop = stringResource(R.string.btn_cancel)
            SaathTheme { VoiceInteractionPanel(panel = panel) { events.add(it) } }
        }
        compose.waitForIdle()
        compose.onNode(hasText(revise)).assertDoesNotExist()
        compose.onNode(hasText("Offline", substring = true)).assertIsDisplayed()
        compose.onNode(hasText(touchOnly)).performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("+12025550123")).performScrollTo().assertIsDisplayed()
        compose.onNode(hasText(open) and hasClickAction()).assertIsDisplayed().assertIsEnabled()
        compose.onNode(hasText(stop) and hasClickAction()).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf(HomeEvent.Stop), events) }
    }

    @Test fun changingCertificateNeverPairsWithThePreviousComputerWhileReading() {
        val result = CompletableDeferred<ByteArray>()
        val reading = CompletableDeferred<Unit>()
        val connected = mutableListOf<ByteArray>()
        val picker = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>,
                    input: I, options: ActivityOptionsCompat?) {
                    dispatchResult<Uri>(requestCode, "content://fixture/certificate".toUri())
                }
            }
        }
        lateinit var choose: String
        lateinit var connect: String
        compose.setContent {
            choose = stringResource(R.string.bridge_change)
            connect = stringResource(R.string.connect_sarvam)
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker) {
                SaathTheme {
                    PairingForm(remembered = true, connect = { cert, _ -> connected.add(cert) }) { _, _ ->
                        reading.complete(Unit)
                        result.await()
                    }
                }
            }
        }
        compose.onNode(hasSetTextAction()).performTextReplacement("0".repeat(8))
        val submit = compose.onNode(hasText(connect) and hasClickAction())
        submit.assertIsEnabled()
        val change = compose.onNode(hasText(choose) and hasClickAction())
        change.performClick()
        compose.waitUntil(5_000) { reading.isCompleted }
        submit.assertIsNotEnabled()
        change.assertIsNotEnabled()
        assertTrue(connected.isEmpty())
        val selected = byteArrayOf(1, 2, 3)
        result.complete(selected)
        submit.assertIsEnabled().performClick()
        compose.runOnIdle { assertArrayEquals(selected, connected.single()) }
    }

    @Test fun failedReadbackSupportsSelectionRevisionRepeatAndCancellation() {
        val events = mutableListOf<HomeEvent>()
        val options = PromptOptions(17, listOf(CommandType.VIDEO_CALL),
            listOf(ContactChoice("a", "Alpha"), ContactChoice("b", "Beta")))
        val panel = VoicePanel.Clarify("Choose", tapReason = "Offline", options = options)
        lateinit var labels: List<String>
        compose.setContent {
            labels = listOf(stringResource(R.string.choose_video), stringResource(R.string.repeat_question),
                stringResource(R.string.voice_stop_label))
            SaathTheme { VoiceInteractionPanel(panel = panel) { events.add(it) } }
        }
        compose.waitForIdle()
        fun tap(text: String) = compose.onNode(hasText(text) and hasClickAction()).performScrollTo().performClick()
        tap("2. Beta")
        labels.take(2).forEach { tap(it) }
        // Stop is fixed in the dialog footer, outside the scrollable choices.
        compose.onNode(hasText(labels.last()) and hasClickAction()).assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(listOf(HomeEvent.Answer(17, Reply.Select("b")),
                HomeEvent.Answer(17, Reply.Choose(CommandType.VIDEO_CALL)),
                HomeEvent.Answer(17, Reply.Repeat), HomeEvent.Stop), events)
        }
    }

    @Test fun actualAndroidIntentIsCapturedWithoutLaunchingAnyPackage() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val launches = mutableListOf<Intent>()
        val results = mutableListOf<NavigationResult>()
        val capture = object : ContextWrapper(app) {
            override fun startActivity(intent: Intent) { launches.add(intent) }
        }
        compose.runOnIdle {
            val navigation = WhatsAppNavigation(SpeechConfiguration(app), capture)
            val person = Contact("Synthetic", whatsAppNumber = "+12025550123")
            val permitted = ConfirmedNavigation(CommandType.VIDEO_CALL, person) { true }
            val revoked = ConfirmedNavigation(CommandType.VOICE_CALL, person) { false }
            for (request in listOf(revoked, permitted, permitted)) {
                navigation.navigate(request) { results.add(it) }
            }
        }
        assertFalse(results.first().success)
        assertEquals(NavigationResult.LINK_SENT, results[1])
        assertFalse(results.last().success)
        val intent = launches.single()
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("com.whatsapp", intent.`package`)
        assertEquals("https://wa.me/12025550123", intent.dataString)
        assertNull(intent.extras)
    }
}
