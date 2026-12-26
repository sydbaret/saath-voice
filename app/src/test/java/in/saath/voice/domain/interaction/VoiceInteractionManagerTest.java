package in.saath.voice.domain.interaction;

import android.Manifest;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Looper;
import androidx.test.core.app.ApplicationProvider;
import in.saath.voice.audio.AudioPlaybackManager;
import in.saath.voice.config.SpeechConfiguration;
import in.saath.voice.domain.Contact;
import in.saath.voice.domain.ContactRepository;
import in.saath.voice.domain.command.CommandParser;
import in.saath.voice.domain.command.CommandType;
import in.saath.voice.speech.SpeechRecognizer;
import in.saath.voice.speech.SpeechFailure;
import in.saath.voice.speech.SpeechResultListener;
import in.saath.voice.speech.SpeechSynthesisProvider;
import java.util.ArrayDeque;
import java.util.ArrayList;
import kotlin.coroutines.CoroutineContext;
import kotlinx.coroutines.CoroutineDispatcher;
import java.util.List;
import java.util.concurrent.TimeUnit;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class VoiceInteractionManagerTest {
    private final SpeechRecognizer mockRecognizer = mock(SpeechRecognizer.class);
    private final SpeechSynthesisProvider mockSynthesis = mock(SpeechSynthesisProvider.class);
    private final AudioPlaybackManager mockPlayback = mock(AudioPlaybackManager.class);
    private final ContactRepository contacts = mock(ContactRepository.class);
    private final List<SpeechResultListener> listeners = new ArrayList<>();
    private final List<CommandType> actions = new ArrayList<>();
    private final TestCallback cb = new TestCallback();
    private VoiceInteractionManager manager;
    private SpeechConfiguration config;
    private SharedPreferences prefs;
    private Function1<? super NavigationResult, Unit> finishNavigation;
    private boolean navigationStopped;
    private AudioPlaybackManager.PlaybackStateListener playbackListener;
    private boolean completePlayback = true;
    private boolean readyImmediately = true;
    private long elapsed;
    private final ArrayDeque<Runnable> queued = new ArrayDeque<>();
    private final CoroutineDispatcher worker = new CoroutineDispatcher() {
        @Override public void dispatch(CoroutineContext context, Runnable block) { queued.add(block); }
    };

    @Before
    public void setUp() {
        Application context = ApplicationProvider.getApplicationContext();
        shadowOf(context).grantPermissions(Manifest.permission.RECORD_AUDIO);
        prefs = context.getSharedPreferences("speech_config", Context.MODE_PRIVATE);
        prefs.edit().clear().apply();
        config = new SpeechConfiguration(context);
        config.setLanguageCode("hi");
        when(contacts.loadAll()).thenReturn(List.of(new Contact("Rishu", "Rishu", "", "")));
        doAnswer(invocation -> {
            SpeechResultListener listener = invocation.getArgument(0);
            listeners.add(listener);
            if (readyImmediately) listener.onReadyForSpeech();
            return null;
        }).when(mockRecognizer).startListening(any());
        when(mockSynthesis.isAvailable()).thenReturn(true);
        doAnswer(invocation -> {
            invocation.<SpeechResultListener>getArgument(1).onResult("prompt.wav");
            return null;
        }).when(mockSynthesis).synthesize(anyString(), any());
        doAnswer(invocation -> {
            playbackListener = invocation.getArgument(0);
            return null;
        }).when(mockPlayback).setListener(any());
        doAnswer(invocation -> {
            if (completePlayback) playbackListener.onPlaybackCompleted();
            return null;
        }).when(mockPlayback).play(anyString());
        ContactNavigation navigation = (confirmed, finish) -> {
            assertEquals("Rishu", confirmed.getContact().getExactName());
            actions.add(confirmed.getAction());
            finishNavigation = finish;
            return () -> navigationStopped = true;
        };
        manager = new VoiceInteractionManager(context, mockRecognizer, new CommandParser(contacts, config),
                navigation, mockSynthesis, config, mockPlayback, () -> elapsed, worker);
        manager.setCallback(cb);
        listeners.clear();
        actions.clear();
    }

    private void say(String transcript) {
        if (!transcript.isBlank()) listeners.get(listeners.size() - 1).onSpeechStarted();
        listeners.get(listeners.size() - 1).onResult(transcript);
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void start_callsOnListening() {
        manager.start();
        assertTrue(cb.onListeningCalled);
    }

    @Test
    public void cueRequiresActualCaptureAndIgnoresStaleOrOutOfOrderReadySignals() {
        readyImmediately = false;
        manager.start();
        assertFalse(cb.onListeningCalled);
        listeners.get(0).onReadyForSpeech();
        assertTrue(cb.onListeningCalled);
        say("voice call Rishu");
        assertEquals(0, cb.replyStarts);
        listeners.get(0).onReadyForSpeech();
        assertEquals(0, cb.replyStarts);
        SpeechResultListener reply = listeners.get(1);
        reply.onReadyForSpeech();
        reply.onReadyForSpeech();
        assertEquals(1, cb.replyStarts);
        reply.onTranscribing();
        shadowOf(Looper.getMainLooper()).idle();
        reply.onReadyForSpeech();
        assertEquals(1, cb.transcriptions);
        assertEquals(1, cb.replyStarts);
        manager.cancel();
        reply.onResult("yes");
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(actions.isEmpty());
    }

    @Test
    public void inputLevelsAreScopedToLiveCaptureAndNeverAuthorizeAReply() {
        readyImmediately = false;
        manager.start();
        SpeechResultListener initial = listeners.get(0);
        initial.onInputLevel(.1f);
        shadowOf(Looper.getMainLooper()).idle();
        initial.onReadyForSpeech();
        initial.onInputLevel(.2f);
        say("voice call Rishu");
        SpeechResultListener reply = listeners.get(1);
        reply.onReadyForSpeech();
        initial.onInputLevel(.3f);
        reply.onInputLevel(.4f);
        reply.onTranscribing();
        reply.onInputLevel(.5f);
        reply.onResult("yes");
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(actions.isEmpty());
        assertNotNull(cb.tapReason);
        manager.cancel();
        reply.onInputLevel(.6f);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(List.of(.2f, .4f), cb.levels);
    }

    @Test
    public void stop_cleansUpResources() {
        manager.start();
        manager.stop();
        verify(mockPlayback).stop();
        verify(mockPlayback).release();
        verify(mockRecognizer, times(2)).stop();
        verify(mockSynthesis, times(2)).stop();
        assertTrue(cb.cancelled);
    }

    @Test
    public void clarificationThenConfirmation_opensOnlyRequestedChat() {
        manager.start();
        say("open chat");
        assertNotNull(cb.clarification);
        say("Rishu");
        assertTrue(cb.prompt.contains("Rishu"));
        assertTrue(actions.isEmpty());
        say("हाँ।");
        assertEquals(List.of(CommandType.OPEN_CHAT), actions);
        assertNull(cb.success);
        finishNavigation.invoke(NavigationResult.CHAT_OPENED);
        shadowOf(Looper.getMainLooper()).idle();
        assertNotNull(cb.success);
        assertFalse(navigationStopped);
    }

    @Test
    public void clarification_usesConfiguredLanguageTemplateOrLocalizedFallback() {
        config.setLanguageCode("bn");
        prefs.edit().putString("clarification_templates", "{\"bn\":{\"recipient\":\"নাম বলুন\"}}").apply();
        manager.start();
        say("call");
        assertEquals("নাম বলুন", cb.clarification);
        manager.cancel();
        prefs.edit().putString("clarification_templates", "broken").apply();
        manager.start();
        say("call");
        assertEquals("কার জন্য?", cb.clarification);
    }

    @Test
    public void missingAndAmbiguousRecipients_getLocalizedInstructions() {
        config.setLanguageCode("bn");
        manager.start();
        say("call Unknown");
        assertTrue(cb.failure.contains("কাউকে পাওয়া যায়নি"));
        assertEquals(Recovery.ADD_CONTACT, cb.recovery);
        when(contacts.loadAll()).thenReturn(List.of(new Contact("Rishu", "", "", ""), new Contact("Rishu", "", "", "")));
        manager.start();
        cb.recovery = null;
        cb.failure = null;
        say("voice call Rishu");
        assertTrue(cb.clarification.contains("একাধিক"));
        assertNull(cb.recovery);
        assertTrue(actions.isEmpty());
    }

    @Test
    public void tapConfirm_opensOnceEvenIfStaleSpeechArrives() {
        config.setLanguageCode("bn");
        manager.start();
        say("video call Rishu");
        assertTrue(cb.prompt.contains("ভিডিও"));
        SpeechResultListener old = listeners.get(1);
        manager.confirm();
        manager.confirm();
        old.onResult("yes");
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(List.of(CommandType.VIDEO_CALL), actions);
        manager.cancel();
        assertTrue(navigationStopped);
        finishNavigation.invoke(NavigationResult.CALL_REQUESTED);
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(cb.success);
    }

    @Test
    public void denialAndNegation_neverStartNavigation() {
        manager.start();
        say("do not call Rishu");
        assertTrue(cb.cancelled);
        assertNull(cb.prompt);
        manager.start();
        say("voice call Rishu");
        say("yesterday");
        assertTrue(actions.isEmpty());
        assertTrue(cb.prompt.contains("Rishu"));
        say("yes no");
        manager.confirm();
        assertTrue(actions.isEmpty());
    }

    @Test
    public void changedContactAndDuplicates_areRejectedBeforeNavigation() {
        manager.start();
        say("voice call Rishu");
        assertNotNull(cb.prompt);
        Contact second = new Contact("Rishu", "Rishu", "", "");
        assertNotNull(second.getId());
        when(contacts.loadAll()).thenReturn(List.of(second));
        manager.confirm();
        assertNotNull(cb.failure);
        cb.failure = null;
        when(contacts.loadAll()).thenReturn(List.of(second, new Contact("Rishu", "Rishu", "", "")));
        manager.start();
        say("voice call Rishu");
        assertNotNull(cb.clarification);
        assertTrue(actions.isEmpty());
    }

    @Test
    public void cancelledOrExpiredConfirmation_cannotAuthorizeALaterRequest() {
        manager.start();
        say("voice call Rishu");
        SpeechResultListener old = listeners.get(1);
        manager.cancel();
        manager.start();
        say("open chat Rishu");
        old.onResult("yes");
        shadowOf(Looper.getMainLooper()).idleFor(config.getConfirmationTimeoutMs(), TimeUnit.MILLISECONDS);
        assertNotNull(cb.failure);
        manager.confirm();
        assertTrue(actions.isEmpty());
    }

    @Test
    public void recognitionErrorIsLocalizedAndDoesNotExposeProviderDiagnostics() {
        config.setLanguageCode("bn");
        manager.start();
        listeners.get(0).onError("Provider diagnostics");
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(cb.failure.contains("কথা চেনার পরিষেবা"));
        assertFalse(cb.failure.contains("diagnostics"));
        assertTrue(actions.isEmpty());
    }

    @Test
    public void recognitionWaitsForPlaybackCompletion() {
        completePlayback = false;
        when(mockSynthesis.isAvailable()).thenReturn(true);
        doAnswer(invocation -> {
            invocation.<SpeechResultListener>getArgument(1).onResult("prompt.wav");
            return null;
        }).when(mockSynthesis).synthesize(anyString(), any());
        manager.start();
        say("find Rishu");
        verify(mockPlayback).play("prompt.wav");
        assertEquals(1, listeners.size());
        var playback = org.mockito.ArgumentCaptor.forClass(AudioPlaybackManager.PlaybackStateListener.class);
        verify(mockPlayback, atLeastOnce()).setListener(playback.capture());
        playback.getValue().onPlaybackCompleted();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(2, listeners.size());
        say("হ্যাঁ");
        assertEquals(List.of(CommandType.FIND), actions);
    }


    @Test
    public void missingReadbackNeverStartsReplyCaptureButExplicitTouchStillWorks() {
        when(mockSynthesis.isAvailable()).thenReturn(false);
        manager.start();
        say("voice call Rishu");
        assertTrue(cb.prompt.contains("WhatsApp"));
        assertNotNull(cb.tapReason);
        assertEquals(0, cb.replyStarts);
        assertEquals(1, listeners.size());
        say("yes"); // queued duplicate result from the command listener
        assertTrue(actions.isEmpty());
        manager.confirm();
        assertEquals(List.of(CommandType.VOICE_CALL), actions);
    }

    @Test
    public void clarificationWithoutPlaybackOffersTouchAndRequiresExplicitRetry() {
        when(mockSynthesis.isAvailable()).thenReturn(false);
        manager.start();
        say("call");
        assertNotNull(cb.clarification);
        assertNotNull(cb.tapReason);
        assertNull(cb.recovery);
        assertEquals(1, listeners.size());
        manager.confirm();
        assertTrue(actions.isEmpty());
    }

    @Test
    public void failedSynthesisCanOnlyArmVoiceAfterDeliberateSuccessfulRepeat() {
        doAnswer(invocation -> {
            SpeechResultListener listener = invocation.getArgument(1);
            listener.onFailure(SpeechFailure.CREDITS);
            listener.onResult("stale.wav");
            return null;
        }).when(mockSynthesis).synthesize(anyString(), any());
        manager.start();
        say("voice call Rishu");
        assertNotNull(cb.tapReason);
        assertEquals(1, listeners.size());
        assertEquals(0, cb.replyStarts);
        verify(mockPlayback, never()).play(anyString());
        doAnswer(invocation -> {
            invocation.<SpeechResultListener>getArgument(1).onResult("repeat.wav");
            return null;
        }).when(mockSynthesis).synthesize(anyString(), any());
        manager.repeatPrompt();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, cb.replyStarts);
        say("yes");
        assertEquals(List.of(CommandType.VOICE_CALL), actions);
    }

    @Test
    public void thrownSynthesisAndPlaybackExceptionsStayTapOnly() {
        doThrow(new IllegalStateException("private diagnostics"))
            .when(mockSynthesis).synthesize(anyString(), any());
        manager.start();
        say("voice call Rishu");
        assertNotNull(cb.tapReason);
        assertFalse(cb.tapReason.contains("private"));
        assertEquals(1, listeners.size());
        manager.cancel();
        cb.tapReason = null;
        doAnswer(invocation -> {
            invocation.<SpeechResultListener>getArgument(1).onResult("prompt.wav");
            return null;
        }).when(mockSynthesis).synthesize(anyString(), any());
        doThrow(new IllegalStateException()).when(mockPlayback).play(anyString());
        manager.start();
        say("open chat Rishu");
        assertNotNull(cb.tapReason);
        assertEquals(2, listeners.size());
        manager.cancel();
        manager.confirm();
        assertTrue(actions.isEmpty());
    }

    @Test
    public void disconnectedSessionCannotPlayReturnedFileOrArmReplyDuringPlayback() {
        when(mockSynthesis.isAvailable()).thenReturn(true, false);
        manager.start();
        say("voice call Rishu");
        verify(mockPlayback, never()).play(anyString());
        assertNotNull(cb.tapReason);
        assertEquals(1, listeners.size());
        cb.tapReason = null;
        completePlayback = false;
        when(mockSynthesis.isAvailable()).thenReturn(true);
        manager.repeatPrompt();
        shadowOf(Looper.getMainLooper()).idle();
        verify(mockPlayback).play("prompt.wav");
        when(mockSynthesis.isAvailable()).thenReturn(false);
        playbackListener.onPlaybackCompleted();
        shadowOf(Looper.getMainLooper()).idle();
        assertNotNull(cb.tapReason);
        assertEquals(1, listeners.size());
        assertTrue(actions.isEmpty());
    }

    @Test
    public void focusLossStopAndStaleCompletionNeverRearmVoice() {
        completePlayback = false;
        manager.start();
        say("voice call Rishu");
        var old = playbackListener;
        old.onPlaybackError("focus denied or lost");
        old.onPlaybackCompleted();
        shadowOf(Looper.getMainLooper()).idle();
        assertNotNull(cb.tapReason);
        assertEquals(1, listeners.size());
        manager.repeatPrompt();
        shadowOf(Looper.getMainLooper()).idle();
        var repeated = playbackListener;
        repeated.onStateChanged(AudioPlaybackManager.PlaybackState.CANCELLED);
        repeated.onPlaybackCompleted();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, listeners.size());
        assertEquals(0, cb.replyStarts);
        manager.cancel();
        old.onPlaybackCompleted();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(actions.isEmpty());
    }

    @Test
    public void conflictingRecognitionEndsSpokenConfirmationAndRejectsLateYes() {
        manager.start();
        say("voice call Rishu");
        SpeechResultListener reply = listeners.get(1);
        reply.onFailure(SpeechFailure.UNCERTAIN);
        reply.onResult("yes");
        shadowOf(Looper.getMainLooper()).idle();
        assertNotNull(cb.tapReason);
        assertEquals(2, listeners.size());
        assertTrue(actions.isEmpty());
        manager.confirm();
        assertEquals(List.of(CommandType.VOICE_CALL), actions);
    }

    @Test
    public void slowReplyGetsSeparateStartCaptureAndTranscriptionBudgets() {
        manager.start();
        say("voice call Rishu");
        SpeechResultListener reply = listeners.get(1);
        advance(6_000);
        reply.onSpeechStarted();
        shadowOf(Looper.getMainLooper()).idle();
        advance(8_000);
        reply.onTranscribing();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, cb.transcriptions);
        advance(14_000);
        say("yes");
        assertEquals(List.of(CommandType.VOICE_CALL), actions);
    }

    @Test
    public void repeatedSpeechStartDoesNotExtendACaptureAndLateTranscriptsExpire() {
        manager.start();
        say("voice call Rishu");
        SpeechResultListener reply = listeners.get(1);
        reply.onSpeechStarted();
        shadowOf(Looper.getMainLooper()).idle();
        advance(28_000);
        reply.onSpeechStarted();
        shadowOf(Looper.getMainLooper()).idle();
        advance(2_000);
        assertEquals(Recovery.RETRY, cb.recovery);
        say("yes");
        manager.start();
        say("voice call Rishu");
        listeners.get(listeners.size() - 1).onTranscribing();
        shadowOf(Looper.getMainLooper()).idle();
        elapsed += 16_001; // Simulated device sleep. Handler time did not advance.
        say("yes");
        manager.confirm();
        assertTrue(actions.isEmpty());
    }

    @Test
    public void tapAfterSleepDoesNotBeatTimeoutRunnable() {
        manager.start();
        say("voice call Rishu");
        elapsed += config.getConfirmationTimeoutMs();
        manager.confirm();
        assertTrue(actions.isEmpty());
        assertNotNull(cb.failure);
    }

    @Test
    public void standaloneUniqueRecipientCanSupplyTheMissingVerbAndFullRequestWins() {
        manager.start();
        say("Rishu");
        assertNotNull(cb.clarification);
        assertNull(cb.prompt);
        say("video call");
        assertTrue(cb.prompt.contains("Rishu"));
        say("yes");
        assertEquals(List.of(CommandType.VIDEO_CALL), actions);
        manager.cancel();
        manager.start();
        say("open chat");
        say("voice call Rishu");
        say("yes");
        assertEquals(List.of(CommandType.VIDEO_CALL, CommandType.VOICE_CALL), actions);
    }

    @Test
    public void incompleteRepliesAreBoundedAndCancelledFieldsCannotLeak() {
        manager.start();
        say("call");
        say("video call");
        assertEquals(2, cb.replyStarts);
        say("open chat");
        assertEquals(Recovery.RETRY, cb.recovery);
        assertNull(cb.prompt);
        manager.start();
        say("Rishu");
        say("cancel");
        manager.start();
        say("call");
        assertNull(cb.prompt);
        manager.confirm();
        assertTrue(actions.isEmpty());
    }

    @Test
    public void competingRecipientsAndPartialCallsAskForOneFullRequest() {
        when(contacts.loadAll()).thenReturn(List.of(new Contact("Joanne")));
        manager.start();
        say("call Ann");
        assertNotNull(cb.clarification);
        assertNull(cb.prompt);
        say("call son aur daughter");
        assertNull(cb.prompt);
        say("cancel");
        manager.confirm();
        assertTrue(actions.isEmpty());
    }

    @Test
    public void unknownEmptyAndCancellationDeliverExactlyOneResponsePerTurn() {
        manager.start();
        say("");
        assertEquals(1, cb.clarifications);
        assertEquals(1, cb.replyStarts);
        say("unknown thing");
        assertEquals(2, cb.clarifications);
        assertEquals(2, cb.replyStarts);
        say("cancel");
        say("yes"); // stale listener
        assertEquals(1, cb.cancellations);
        assertNull(cb.failure);
        assertNull(cb.prompt);
        assertTrue(actions.isEmpty());
        manager.start();
        say("unknown thing");
        say("unknown thing");
        say("unknown thing");
        assertEquals(1, cb.failures);
        assertEquals(Recovery.RETRY, cb.recovery);
        assertNotNull(cb.failure);
        assertNull(cb.success);
    }

    @Test
    public void unspecifiedCallRequiresTypeThenAnIndependentConfirmation() {
        for (String command : List.of("call Rishu", "Rishu को कॉल करो", "Rishu কল করো")) {
            manager.start();
            cb.prompt = null;
            cb.clarification = null;
            say(command);
            assertNotNull(cb.clarification);
            assertNull(cb.prompt);
            manager.confirm();
            assertTrue(actions.isEmpty());
            say("video");
            assertTrue(cb.prompt.contains("वीडियो"));
            assertTrue(cb.prompt.contains("Rishu"));
            say("cancel");
            assertTrue(actions.isEmpty());
        }
    }

    @Test
    public void changingRecipientAndTypeRevokesEachEarlierAnswer() {
        when(contacts.loadAll()).thenReturn(List.of(new Contact("Rishu"), new Contact("Other")));
        manager.start();
        say("video call Other");
        var first = listeners.get(1);
        say("I meant Rishu");
        assertTrue(cb.prompt.contains("Rishu"));
        assertTrue(cb.prompt.contains("वीडियो"));
        var second = listeners.get(2);
        say("voice instead");
        assertTrue(cb.prompt.contains("वॉइस"));
        first.onResult("yes");
        second.onResult("yes");
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(actions.isEmpty());
        say("yes");
        assertEquals(List.of(CommandType.VOICE_CALL), actions);
    }

    @Test
    public void spokenSelectionRetainsTheActionAndOnlyAnOfferedPersonCanBeTapped() {
        Contact one = new Contact("Other", "", "", "", "o", "friend");
        Contact two = new Contact("Rishu", "", "", "", "r", "friend");
        when(contacts.loadAll()).thenReturn(List.of(one, two, new Contact("Third", "", "", "", "t")));
        manager.start();
        say("video call my friend");
        assertTrue(cb.clarification.contains("Rishu"));
        manager.selectContact("t");
        assertNull(cb.prompt);
        say("second");
        assertTrue(cb.prompt.contains("Rishu"));
        say("repeat");
        assertTrue(actions.isEmpty());
        say("yes");
        assertEquals(List.of(CommandType.VIDEO_CALL), actions);
    }

    @Test
    public void explicitReplacementAfterNoRequiresAnotherReadbackAndAnotherAnswer() {
        when(contacts.loadAll()).thenReturn(List.of(new Contact("Other"), new Contact("Rishu")));
        manager.start();
        say("voice call Other");
        say("no, I meant Rishu");
        assertTrue(cb.prompt.contains("Rishu"));
        say("no, video instead");
        assertTrue(cb.prompt.contains("वीडियो"));
        assertTrue(actions.isEmpty());
        say("yes");
        assertEquals(List.of(CommandType.VIDEO_CALL), actions);
    }

    @Test
    public void partialFindNeedsExactIdentityWhenSwitchingToCall() {
        when(contacts.loadAll()).thenReturn(List.of(new Contact("Joanne")));
        manager.start();
        say("find Ann");
        assertTrue(cb.prompt.contains("Joanne"));
        say("video");
        assertNotNull(cb.clarification);
        manager.confirm();
        say("yes");
        assertTrue(actions.isEmpty());
    }

    @Test
    public void conflictingFinalCallbacksAndUncertainRepliesNeverAuthorize() {
        for (String reply : List.of("no", "cancel", "voice", "video", "maybe")) {
            manager.start();
            say("voice call Rishu");
            var answer = listeners.get(listeners.size() - 1);
            answer.onResult("yes");
            answer.onResult(reply);
            shadowOf(Looper.getMainLooper()).idle();
            assertTrue(actions.isEmpty());
            manager.cancel();
        }
        for (String reply : List.of("", "maybe", "yes?", "शायद", "হয়তো")) {
            manager.start();
            say("video call Rishu");
            say(reply);
            say("yes");
            assertTrue(actions.isEmpty());
            manager.cancel();
        }
    }

    @Test
    public void affirmativeTranscriptWithoutReplySpeechOnsetCannotApprove() {
        manager.start();
        say("video call Rishu");
        var reply = listeners.get(1);
        reply.onTranscribing();
        reply.onResult("yes");
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(actions.isEmpty());
        assertNotNull(cb.tapReason);
        reply.onSpeechStarted();
        reply.onResult("yes");
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(actions.isEmpty());
        manager.cancel();
    }

    private void directory(int size) {
        List<Contact> contactsToLoad = new ArrayList<>();
        for (int i = 1; i < size; i++) contactsToLoad.add(new Contact("Sample " + i));
        contactsToLoad.add(new Contact("Rishu"));
        when(contacts.loadAll()).thenReturn(List.copyOf(contactsToLoad));
    }

    private void runWorker() throws InterruptedException {
        assertEquals(1, queued.size());
        Thread thread = new Thread(queued.remove());
        thread.start();
        thread.join(5_000);
        assertFalse("Worker should finish the snapshot", thread.isAlive());
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void largerDirectoriesScanAwayFromMainAndRecheckOnceBeforeActing() throws InterruptedException {
        int completed = 0;
        for (int size : List.of(10, 100, 1_000)) {
            directory(size);
            cb.prompt = null;
            manager.start();
            say("voice call Rishu");
            if (size > 10) {
                assertNull(cb.prompt);
                runWorker();
            }
            assertNotNull(cb.prompt);
            manager.confirm();
            manager.confirm();
            if (size > 10) {
                assertEquals(completed, actions.size());
                runWorker();
            }
            assertEquals(++completed, actions.size());
            assertTrue(queued.isEmpty());
            manager.cancel();
        }
    }

    @Test
    public void cancelledExpiredOrChangedDirectoryCannotAuthorizeQueuedWork() throws InterruptedException {
        directory(100);
        manager.start();
        say("voice call Rishu");
        manager.cancel();
        runWorker();
        assertNull(cb.prompt);
        manager.start();
        say("voice call Rishu");
        runWorker();
        manager.confirm();
        manager.cancel();
        runWorker();
        assertTrue(actions.isEmpty());
        manager.start();
        say("voice call Rishu");
        runWorker();
        manager.confirm();
        directory(100); // replaced immutable snapshot, same labels
        runWorker();
        assertEquals(1, cb.failures);
        assertTrue(actions.isEmpty());
        manager.start();
        say("voice call Rishu");
        runWorker();
        manager.confirm();
        elapsed += config.getConfirmationTimeoutMs();
        runWorker();
        assertEquals(2, cb.failures);
        assertTrue(actions.isEmpty());
    }

    private void advance(long millis) {
        elapsed += millis;
        shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS);
    }

    static class TestCallback implements VoiceInteractionManager.InteractionCallback {
        final List<Float> levels = new ArrayList<>();
        boolean onListeningCalled;
        boolean cancelled;
        String prompt;
        String clarification;
        String success;
        String failure;
        Recovery recovery;
        String tapReason;
        int replyStarts;
        int transcriptions;
        int clarifications;
        int cancellations;
        int failures;

        @Override public void onReplyListening() { replyStarts++; }
        @Override public void onInputLevel(float level) { levels.add(level); }
        @Override public void onTranscribing() { transcriptions++; }
        @Override public void onTapRequired(String reason) { tapReason = reason; }
        @Override public void onRecovery(String reason, Recovery recovery) {
            this.recovery = recovery;
            onFailure(reason);
        }

        @Override public void onListening() { onListeningCalled = true; }
        @Override public void onUnderstanding(String raw) {}
        @Override public void onIdentifyingContact(String contactName) { clarifications++; clarification = contactName; }
        @Override public void onConfirmation(String prompt) { this.prompt = prompt; }
        @Override public void onPerformingAction() {}
        @Override public void onSuccess(String result) { success = result; }
        @Override public void onFailure(String error) { failures++; failure = error; }
        @Override public void onCancelled() { cancellations++; cancelled = true; }
    }
}
