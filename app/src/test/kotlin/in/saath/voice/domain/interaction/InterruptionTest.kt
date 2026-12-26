package `in`.saath.voice.domain.interaction

import android.Manifest
import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.lifecycle.SavedStateHandle
import `in`.saath.voice.accessibility.WhatsAppNavigation
import `in`.saath.voice.backend.BackendConnectionManager
import `in`.saath.voice.backend.BackendState
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.ContactRepository
import `in`.saath.voice.domain.command.CommandParser
import `in`.saath.voice.domain.command.CommandType
import `in`.saath.voice.language.LanguageManager
import `in`.saath.voice.speech.SpeechFailure
import `in`.saath.voice.speech.SpeechRecognizer
import `in`.saath.voice.speech.SpeechResultListener
import `in`.saath.voice.speech.SpeechSynthesisProvider
import `in`.saath.voice.ui.HomeViewModel
import `in`.saath.voice.ui.ContactEditorViewModel
import `in`.saath.voice.ui.Reply
import `in`.saath.voice.ui.VoicePanel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.*
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import java.util.concurrent.TimeUnit

/** The production manager, ViewModel and navigation adapter. Only capture, sound and intent delivery are fakes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InterruptionTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val main = shadowOf(Looper.getMainLooper())
    private val config = SpeechConfiguration(app)
    private val contacts = mock(ContactRepository::class.java)
    private val person = Contact("Alpha", whatsAppNumber = "+12025550123")
    private val people = MutableStateFlow(listOf(person))
    private val backend = mock(BackendConnectionManager::class.java)
    private val provider = MutableStateFlow(BackendState(connected = true, provider = "saaras", generation = 7))
    private val recognition = mock(SpeechRecognizer::class.java)
    private val synthesis = mock(SpeechSynthesisProvider::class.java)
    private val listeners = mutableListOf<SpeechResultListener>()
    private val prompts = mutableListOf<SpeechResultListener>()
    private val playback = mutableListOf<(Boolean) -> Unit>()
    private val launches = mutableListOf<Intent>()
    private var elapsed = 0L
    private val clock = ElapsedClock { elapsed }
    private var beforeIntent = {}
    private val launcher = object : ContextWrapper(app) {
        override fun startActivity(intent: Intent) { launches.add(intent) }
        override fun getSystemService(name: String): Any? {
            if (name == Context.POWER_SERVICE) beforeIntent()
            return super.getSystemService(name)
        }
    }
    private val owner = VoiceOwner()
    private val navigation = WhatsAppNavigation(config, launcher, clock)
    private var releases = 0
    private val discarded = mutableListOf<String>()
    private val audio = object : PromptAudio {
        override fun play(path: String, completed: (Boolean) -> Unit) { playback.add(completed) }
        override fun stop() = Unit
        override fun discard(path: String) { discarded.add(path) }
        override fun release() { releases++ }
    }

    private fun panel(): HomeViewModel {
        val manager = VoiceInteractionManager(app, recognition, CommandParser(contacts, config),
            navigation, synthesis, config, audio, clock, Dispatchers.Unconfined, backend, owner)
        return HomeViewModel(LanguageManager(app, config), contacts, backend, manager)
    }
    private lateinit var home: HomeViewModel

    @Before fun setup() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        `when`(contacts.contacts).thenReturn(people)
        `when`(contacts.loadAll()).thenAnswer { people.value }
        `when`(backend.state).thenReturn(provider)
        `when`(recognition.providerName).thenReturn("saaras")
        `when`(synthesis.isAvailable).thenReturn(true)
        doAnswer {
            listeners.add(it.getArgument(0))
            listeners.last().onReadyForSpeech()
            null
        }.`when`(recognition).startListening(any())
        doAnswer { prompts.add(it.getArgument(1)); null }.`when`(synthesis).synthesize(anyString(), any())
        home = panel()
    }

    private fun say(text: String) {
        listeners.last().onSpeechStarted()
        listeners.last().onResult(text)
        main.idle()
    }

    private fun read() {
        prompts.last().onResult("owned.wav")
        main.idle()
        playback.last()(true)
        main.idle()
    }

    @Test fun manualReviewAndCorrectionsNeverNeedSpeechAndOnlyTheFinalQuestionCanOpenWhatsApp() {
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)
        provider.value = BackendState(provider = "saaras")
        val other = Contact("Beta", whatsAppNumber = "+12025550124")
        people.value = listOf(person, other)
        home.touchSelectPerson(person.id)
        assertEquals(person, home.state.value.selectedPerson)
        assertFalse(home.requestPermission())
        home.touchSelectAction(CommandType.VIDEO_CALL)
        assertNull(home.state.value.selectedPerson)
        val initial = home.state.value.voice as VoicePanel.Confirm
        assertTrue(initial.options.manual)
        assertEquals(person.exactName, initial.options.person)
        assertEquals(person.whatsAppNumber, initial.options.number)
        assertEquals(CommandType.VIDEO_CALL, initial.options.action)
        home.answer(initial.options.revision, Reply.ChangePerson)
        val picker = home.state.value.voice as VoicePanel.Clarify
        assertTrue(picker.options.manual)
        home.answer(picker.options.revision, Reply.Select(other.id))
        val corrected = home.state.value.voice as VoicePanel.Confirm
        home.answer(corrected.options.revision, Reply.Choose(CommandType.OPEN_CHAT))
        val final = home.state.value.voice as VoicePanel.Confirm
        assertEquals(CommandType.OPEN_CHAT, final.options.action)
        assertEquals(other.whatsAppNumber, final.options.number)
        home.answer(initial.options.revision, Reply.Confirm)
        home.answer(corrected.options.revision, Reply.Confirm)
        assertTrue(launches.isEmpty())
        home.answer(final.options.revision, Reply.Confirm)
        home.answer(final.options.revision, Reply.Confirm)
        main.idle()
        assertEquals("https://wa.me/12025550124", launches.single().dataString)
        assertTrue(home.state.value.voice is VoicePanel.Success)
        assertTrue(listeners.isEmpty())
        assertTrue(prompts.isEmpty())
    }

    @Test fun manualReviewRejectsReassignmentInterruptionLockExpiryAndDuplicateNumbers() {
        val guard = shadowOf(app.getSystemService(KeyguardManager::class.java))
        val reassigned = person.copy(whatsAppNumber = "+12025550124")
        for (stage in 0..6) {
            people.value = listOf(person)
            home.touchSelectPerson(person.id)
            if (stage == 0) people.value = listOf(reassigned)
            if (stage == 6) people.value = listOf(person, Contact("Beta", whatsAppNumber = person.whatsAppNumber))
            home.touchSelectAction(CommandType.VOICE_CALL)
            when (stage) {
                1 -> people.value = listOf(reassigned)
                2 -> home.foregroundLost()
                3 -> guard.setIsDeviceLocked(true)
                4 -> elapsed += VoiceTurn.MAX_SESSION_MS
                5 -> beforeIntent = { people.value = listOf(reassigned) }
            }
            home.confirm()
            main.idle()
            guard.setIsDeviceLocked(false)
            beforeIntent = {}
            assertTrue("Unsafe dispatch at stage $stage", launches.isEmpty())
            if (stage == 2) assertNull(home.state.value.voice)
            else assertEquals(Recovery.CONTACTS, (home.state.value.voice as VoicePanel.Error).recovery)
            home.dismiss()
        }
    }

    @Test fun aSpokenPhotoRequestOnlyShowsThePersonsActions() {
        home.start(true)
        say("photo Alpha")
        assertEquals(person, home.state.value.selectedPerson)
        assertNull(home.state.value.voice)
        assertNull(home.state.value.photoPreview)
        assertTrue(prompts.isEmpty())
        assertTrue(launches.isEmpty())
        home.touchCancel()
        assertNull(home.state.value.selectedPerson)
        home.start(true)
        say("photo")
        val picker = home.state.value.voice as VoicePanel.Clarify
        home.answer(picker.options.revision, Reply.Select(person.id))
        assertEquals(person, home.state.value.selectedPerson)
        home.answer(picker.options.revision, Reply.Confirm)
        assertTrue(launches.isEmpty())
    }

    @Test fun missingProviderOffersSettingsWithoutStartingAFallbackSession() {
        home.start(true)
        main.idle()
        listeners.single().onFailure(SpeechFailure.UNAVAILABLE)
        main.idle()
        assertEquals(Recovery.SETTINGS, (home.state.value.voice as VoicePanel.Error).recovery)
        assertEquals(1, listeners.size)
        assertTrue(launches.isEmpty())
    }

    @Test fun sleepingPastPermissionDeadlineCannotStartTheMicrophoneOnWake() {
        assertTrue(home.requestPermission())
        ShadowSystemClock.simulateDeepSleep(Duration.ofSeconds(31))
        home.permissionResult(granted = true, locked = false)
        main.idle()
        assertTrue(listeners.isEmpty())
        assertTrue(home.requestPermission())
        home.permissionResult(granted = true, locked = false)
        main.idle()
        assertEquals(1, listeners.size)
        home.dismiss()
    }

    @Test fun permissionToTeachAlsoExpiresWhileAsleep() {
        val editor = ContactEditorViewModel(person.id, contacts, recognition, CommandParser(contacts, config),
            SavedStateHandle())
        assertTrue(editor.requestSpeech(false))
        ShadowSystemClock.simulateDeepSleep(Duration.ofSeconds(31))
        editor.permissionResult(true)
        main.idle()
        assertTrue(listeners.isEmpty())
        assertTrue(editor.requestSpeech(false))
        editor.permissionResult(true)
        assertEquals(1, listeners.size)
        editor.cancelSpeech()
    }

    @Test fun aDeliveredCancellationBeatsAnOverlappingRepeat() {
        home.start(true)
        say("video call Alpha")
        read()
        val panel = home.state.value.voice as VoicePanel.Confirm
        listeners.last().onResult("cancel")
        home.answer(panel.options.revision, Reply.Repeat)
        main.idle()
        assertNull(home.state.value.voice)
        assertEquals(1, prompts.size)
        assertTrue(launches.isEmpty())
    }

    @Test fun hesitationAfterAnAffirmativeCannotLaunchAChat() {
        for (reply in listOf("yes...", "हाँ. . .", "হ্যাঁ...", "yes…")) {
            home.start(true)
            say("video call Alpha")
            read()
            say(reply)
            assertTrue(reply, launches.isEmpty())
            assertNotNull((home.state.value.voice as VoicePanel.Confirm).tapReason)
            home.dismiss()
        }
    }

    @Test fun explicitSelectionFromPartialFindSurvivesAChangeOfActionButRequiresFreshConsent() {
        val other = Contact("Alphonse", whatsAppNumber = "+12025550124")
        people.value = listOf(person, other)
        home.start(true)
        say("find Alph")
        val list = home.state.value.voice as VoicePanel.Clarify
        assertEquals(listOf(person.id, other.id), list.options.people.map { it.id })
        read()
        say("second")
        val find = home.state.value.voice as VoicePanel.Confirm
        assertTrue(list.options.multipleMatches)
        assertEquals(other.exactName, list.options.people.last().label)
        assertEquals(other.whatsAppNumber, find.options.number)
        assertEquals(other.exactName, find.options.person)
        assertEquals(CommandType.FIND, find.options.action)
        assertFalse(find.prompt.contains(other.whatsAppNumber!!))
        home.answer(find.options.revision, Reply.Choose(CommandType.VIDEO_CALL))
        val video = home.state.value.voice as VoicePanel.Confirm
        assertEquals(other.whatsAppNumber, video.options.number)
        assertEquals(other.exactName, video.options.person)
        assertEquals(CommandType.VIDEO_CALL, video.options.action)
        assertNotEquals(find.options.revision, video.options.revision)
        assertFalse(CommandType.VIDEO_CALL in video.options.actions)
        home.answer(find.options.revision, Reply.Confirm)
        assertTrue(launches.isEmpty())
        home.answer(video.options.revision, Reply.Confirm)
        main.idle()
        assertEquals("https://wa.me/12025550124", launches.single().dataString)
    }

    @Test fun interruptionsAndQueuedCallbacksFromEveryPhaseLeaveNoAuthority() {
        repeat(3) {
            for (stage in 0..7) {
                home.start(true)
                home.start(true)
                when (stage) {
                    0 -> Unit
                    1 -> listeners.last().onTranscribing()
                    2 -> listeners.last().onResult("video call Alpha")
                    3 -> say("call Alpha")
                    4 -> say("video call Alpha")
                    5 -> { say("video call Alpha"); prompts.last().onResult("late.wav") }
                    6 -> { say("video call Alpha"); prompts.last().onResult("playing.wav"); main.idle() }
                    7 -> { say("video call Alpha"); read(); listeners.last().onResult("yes") }
                }
                home.foregroundLost()
                home.confirm()
                listeners.last().onResult("yes")
                playback.lastOrNull()?.invoke(true)
                main.idleFor(121, TimeUnit.SECONDS)
                assertNull(home.state.value.voice)
                assertTrue(launches.isEmpty())
            }
        }
        assertEquals(24, releases)
        assertEquals(3, discarded.count { it == "late.wav" })
        assertEquals(27, listeners.size)
    }

    @Test fun providerLossDuringUploadPlaybackOrApprovalCannotSwitchOrReplay() {
        for (stage in 0..3) {
            provider.value = BackendState(connected = true, provider = "saaras", generation = 10L + stage)
            home.start(true)
            if (stage == 0) listeners.last().onTranscribing() else say("video call Alpha")
            if (stage == 2) { prompts.last().onResult("playing.wav"); main.idle() }
            if (stage == 3) { read(); listeners.last().onResult("yes") }
            provider.value = BackendState(provider = "saaras", generation = 100L + stage)
            val count = listeners.size
            playback.lastOrNull()?.invoke(true)
            listeners.last().onResult("yes")
            main.idle()
            home.confirm()
            assertTrue(home.state.value.voice is VoicePanel.Error)
            home.start(true)
            assertEquals(count, listeners.size)
            assertTrue(launches.isEmpty())
        }
    }

    @Test fun expiryDeletionSameIdReassignmentAndLockAreCheckedAtDispatch() {
        for (stage in 0..4) {
            people.value = listOf(person)
            home.start(true)
            say("video call Alpha")
            read()
            val guard = shadowOf(app.getSystemService(KeyguardManager::class.java))
            when (stage) {
                0 -> people.value = emptyList()
                1 -> people.value = listOf(person.copy(whatsAppNumber = "+12025550124"))
                2 -> guard.setIsDeviceLocked(true)
                3 -> beforeIntent = { people.value = listOf(person.copy(exactName = "Changed")) }
                4 -> beforeIntent = { elapsed += config.confirmationTimeoutMs }
            }
            say("yes")
            home.confirm()
            guard.setIsDeviceLocked(false)
            beforeIntent = {}
            assertTrue("Unsafe dispatch at stage $stage", launches.isEmpty())
        }
    }

    @Test fun queuedChangeOrCancellationWinsOverTheOldTouchAndDuplicateResults() {
        home.start(true)
        say("video call Alpha")
        read()
        listeners.last().onResult("voice")
        home.confirm()
        main.idle()
        assertTrue(launches.isEmpty())
        read()
        listeners.last().onResult("cancel")
        listeners.last().onResult("yes")
        home.confirm()
        main.idle()
        assertTrue(launches.isEmpty())
        assertNull(home.state.value.voice)
    }

    @Test fun competingPanelAndFailedNetworkNeverRepeatAnUploadOrStartAnotherProvider() {
        home.start(true)
        say("video call Alpha")
        val another = panel()
        another.start(true)
        assertTrue(another.state.value.voice is VoicePanel.Error)
        assertEquals(1, listeners.size)
        prompts.single().onFailure(SpeechFailure.NETWORK)
        prompts.single().onResult("late.wav")
        main.idle()
        assertNotNull((home.state.value.voice as VoicePanel.Confirm).tapReason)
        home.dismiss()
        assertTrue(launches.isEmpty())
        assertEquals(1, listeners.size)
        assertEquals(1, prompts.size)
        another.start(true)
        say("call Alpha")
        read()
        say("video")
        read()
        val yes = listeners.last()
        yes.onSpeechStarted()
        yes.onResult("yes")
        yes.onResult("yes")
        main.idle()
        another.confirm()
        assertEquals("https://wa.me/12025550123", launches.single().dataString)
        assertEquals("com.whatsapp", launches.single().`package`)
        assertTrue(another.state.value.voice is VoicePanel.Success)
    }
}
