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
import in.saath.voice.speech.SpeechResultListener;
import in.saath.voice.speech.SpeechSynthesisProvider;
import java.util.ArrayList;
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
            listeners.add(invocation.getArgument(0));
            return null;
        }).when(mockRecognizer).startListening(any());
        ContactNavigation navigation = (action, name, finish) -> {
            assertEquals("Rishu", name);
            actions.add(action);
            finishNavigation = finish;
            return () -> navigationStopped = true;
        };
        manager = new VoiceInteractionManager(context, mockRecognizer, new CommandParser(contacts, config),
                navigation, mockSynthesis, config, mockPlayback);
        manager.setCallback(cb);
    }

    private void say(String transcript) {
        listeners.get(listeners.size() - 1).onResult(transcript);
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void start_callsOnListening() {
        manager.start();
        assertTrue(cb.onListeningCalled);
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
        when(contacts.loadAll()).thenReturn(List.of(new Contact("Rishu", "", "", ""), new Contact("Rishu", "", "", "")));
        manager.start();
        say("call Rishu");
        assertTrue(cb.failure.contains("একাধিক"));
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
        say("call Rishu");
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
        say("call Rishu");
        assertNotNull(cb.prompt);
        Contact second = new Contact("Rishu", "Rishu", "", "");
        assertNotNull(second.getId());
        when(contacts.loadAll()).thenReturn(List.of(second));
        manager.confirm();
        assertNotNull(cb.failure);
        cb.failure = null;
        when(contacts.loadAll()).thenReturn(List.of(second, new Contact("Rishu", "Rishu", "", "")));
        manager.start();
        say("call Rishu");
        assertNotNull(cb.failure);
        assertTrue(actions.isEmpty());
    }

    @Test
    public void cancelledOrExpiredConfirmation_cannotAuthorizeALaterRequest() {
        manager.start();
        say("call Rishu");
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

    static class TestCallback implements VoiceInteractionManager.InteractionCallback {
        boolean onListeningCalled;
        boolean cancelled;
        String prompt;
        String clarification;
        String success;
        String failure;

        @Override public void onListening() { onListeningCalled = true; }
        @Override public void onUnderstanding(String raw) {}
        @Override public void onIdentifyingContact(String contactName) { clarification = contactName; }
        @Override public void onConfirmation(String prompt) { this.prompt = prompt; }
        @Override public void onPerformingAction() {}
        @Override public void onSuccess(String result) { success = result; }
        @Override public void onFailure(String error) { failure = error; }
        @Override public void onCancelled() { cancelled = true; }
    }
}
