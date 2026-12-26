package `in`.saath.voice.ui

import `in`.saath.voice.R
import `in`.saath.voice.accessibility.WhatsAppNavigation
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.command.CommandType
import `in`.saath.voice.domain.interaction.ConfirmedNavigation
import `in`.saath.voice.domain.interaction.ContactChoice
import `in`.saath.voice.domain.interaction.NavigationResult
import `in`.saath.voice.domain.interaction.PromptOptions
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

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
        fun tap(text: String) = compose.onNode((hasText(text) or hasContentDescription(text)) and hasClickAction()).performScrollTo().performClick()
        tap("2. Beta")
        tap(labels.first())
        compose.onNode(hasContentDescription(labels[1]) and hasClickAction()).assertIsDisplayed().performClick()
        // Stop is fixed in the dialog footer, outside the scrollable choices.
        compose.onNode(hasText(labels.last()) and hasClickAction()).assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(listOf(HomeEvent.Answer(17, Reply.Select("b")),
                HomeEvent.Answer(17, Reply.Choose(CommandType.VIDEO_CALL)),
                HomeEvent.Answer(17, Reply.Repeat), HomeEvent.Stop), events)
        }
    }

    @Test fun correctionReplacesIdentityAndBusyRepliesCannotAuthorize() {
        val events = mutableListOf<HomeEvent>()
        val first = VoicePanel.Confirm("Spoken prompt", options = PromptOptions(
            revision = 10, person = "First", number = "+12025550123", action = CommandType.VIDEO_CALL,
            actions = listOf(CommandType.VOICE_CALL)
        ))
        val panel = mutableStateOf(first)
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        fun button(id: Int) = compose.onNode((hasText(app.getString(id)) or hasContentDescription(app.getString(id)))
            and hasClickAction() and hasAnyAncestor(isDialog()))
        compose.setContent { SaathTheme { VoiceInteractionPanel(panel = panel.value) { events.add(it) } } }
        compose.onNode(hasText("Spoken prompt")).assertDoesNotExist()
        compose.onNode(hasText("First")).assertIsDisplayed()
        compose.onNode(hasText("+12025550123")).assertIsDisplayed()
        compose.onNode(hasText(app.getString(R.string.choose_video))).assertIsDisplayed()
        compose.onNode(hasText(app.getString(R.string.confirm_link_call))).assertIsDisplayed()
        button(R.string.choose_voice).assertDoesNotExist()
        button(R.string.change_action).performScrollTo().performClick()
        button(R.string.open_whatsapp).assertDoesNotExist()
        button(R.string.choose_voice).performScrollTo().performClick()
        button(R.string.change_person).performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        compose.runOnIdle {
            assertEquals(listOf(HomeEvent.Answer(10, Reply.UseTouch),
                HomeEvent.Answer(10, Reply.Choose(CommandType.VOICE_CALL)),
                HomeEvent.Answer(10, Reply.ChangePerson)), events)
            panel.value = first.copy(cue = VoicePanel.Cue.TRANSCRIBING,
                options = first.options.copy(revision = 12, person = "Second", number = null))
        }
        compose.onNode(hasText("First")).assertDoesNotExist()
        compose.onNode(hasText("+12025550123")).assertDoesNotExist()
        button(R.string.choose_voice).assertDoesNotExist()
        compose.onNode(hasText("Second")).assertIsDisplayed()
        compose.onNode(hasText(app.getString(R.string.confirm_manual_call))).assertIsDisplayed()
        button(R.string.open_whatsapp).performScrollTo().assertIsNotEnabled()
        button(R.string.repeat_question).assertIsNotEnabled()
        button(R.string.btn_cancel).assertIsDisplayed().assertIsEnabled()
        compose.mainClock.advanceTimeBy(1_000)
        compose.runOnIdle { panel.value = panel.value.copy(cue = VoicePanel.Cue.LISTENING) }
        button(R.string.open_whatsapp).performScrollTo().assertIsEnabled().assertHeightIsAtLeast(48.dp).performClick()
        compose.runOnIdle {
            assertEquals(4, events.size)
            assertEquals(HomeEvent.Answer(12, Reply.Confirm), events.last())
        }
    }

    @Test fun switchingToTouchDuringProcessingKeepsThePersonAndRequiresAFreshTap() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val events = mutableListOf<HomeEvent>()
        val request = PromptOptions(41, person = "Maya", action = CommandType.VIDEO_CALL, number = "+12025550123")
        val panel = mutableStateOf(VoicePanel.Confirm("Review", VoicePanel.Cue.TRANSCRIBING, options = request))
        compose.setContent {
            SaathTheme {
                VoiceInteractionPanel(panel = panel.value) { event ->
                    events.add(event)
                    if (event == HomeEvent.Answer(41, Reply.UseTouch)) {
                        panel.value = VoicePanel.Confirm("Review", options = request.copy(revision = 42, manual = true))
                    }
                }
            }
        }
        fun button(id: Int) = compose.onNode(hasText(app.getString(id)) and hasClickAction())
        button(R.string.open_whatsapp).performScrollTo().assertIsNotEnabled()
        button(R.string.use_touch).assertIsEnabled().performClick()
        button(R.string.use_touch).assertDoesNotExist()
        compose.onNode(hasContentDescription(app.getString(R.string.repeat_question))).assertDoesNotExist()
        compose.onNode(hasText("Maya")).performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("+12025550123")).performScrollTo().assertIsDisplayed()
        assertEquals(listOf(HomeEvent.Answer(41, Reply.UseTouch)), events)
        compose.mainClock.advanceTimeBy(1000)
        button(R.string.open_whatsapp).performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(HomeEvent.Answer(42, Reply.Confirm), events.last()) }
    }

    @Test fun quickSecondTapOnARecipientCannotOpenWhatsApp() {
        val events = mutableListOf<HomeEvent>()
        val panel = mutableStateOf<VoicePanel>(VoicePanel.Clarify("Who?", options = PromptOptions(
            revision = 71, people = listOf(ContactChoice("id", "Example"))
        )))
        val open = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.open_whatsapp)
        compose.setContent {
            SaathTheme {
                VoiceInteractionPanel(panel = panel.value) {
                    events.add(it)
                    panel.value = VoicePanel.Confirm("Example", options = PromptOptions(
                        revision = 72, person = "Example", action = CommandType.OPEN_CHAT
                    ))
                }
            }
        }
        compose.onNode(hasText("1. Example") and hasClickAction()).performClick()
        val approve = compose.onNode(hasText(open) and hasClickAction())
        approve.assertIsNotEnabled()
        compose.mainClock.advanceTimeBy(1_000)
        approve.assertIsEnabled()
        compose.runOnIdle { assertEquals(listOf(HomeEvent.Answer(71, Reply.Select("id"))), events) }
    }

    @Test fun longReviewCanBeReadWithTapsWithoutSendingAnAnswer() {
        val events = mutableListOf<HomeEvent>()
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        fun button(id: Int) = compose.onNode(hasText(app.getString(id)) and hasClickAction())
        val panel = VoicePanel.Confirm("Spoken", options = PromptOptions(
            revision = 79, person = "নমুনা ".repeat(120), action = CommandType.VIDEO_CALL, number = "+12025550123"
        ))
        compose.setContent { SaathTheme { VoiceInteractionPanel(panel = panel) { events.add(it) } } }
        val more = app.getString(R.string.review_more)
        var taps = 0
        while (compose.onAllNodes(hasText(more)).fetchSemanticsNodes().isNotEmpty() && taps < 32) {
            button(R.string.btn_cancel).assertIsDisplayed()
            button(R.string.review_more).assertIsDisplayed().performClick()
            compose.mainClock.advanceTimeBy(1_000)
            taps++
        }
        assertTrue(taps in 1..31)
        button(R.string.open_whatsapp).assertIsDisplayed()
        button(R.string.review_top).performClick()
        compose.mainClock.advanceTimeBy(1_000)
        button(R.string.review_more).assertIsDisplayed()
        button(R.string.btn_cancel).performClick()
        compose.runOnIdle { assertEquals(listOf(HomeEvent.Stop), events) }
    }

    @Test fun photoHandoffIncludesOnlyTheChosenImageAndReadAccess() {
        val image = "content://fixture/chosen.png".toUri()
        val intent = photoIntent(image)
        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("com.whatsapp", intent.`package`)
        assertEquals("image/*", intent.type)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags)
        assertEquals(1, intent.clipData!!.itemCount)
        assertEquals(image, intent.clipData!!.getItemAt(0).uri)
        assertEquals(setOf(Intent.EXTRA_STREAM), intent.extras!!.keySet())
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
