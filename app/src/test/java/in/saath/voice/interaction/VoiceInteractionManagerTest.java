package in.saath.voice.interaction;
import android.content.Context;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import in.saath.voice.audio.AudioPlaybackManager;
import in.saath.voice.interaction.VoiceInteractionManager.ConversationState;
import in.saath.voice.command.CommandType;
import in.saath.voice.command.CommandParser;
import in.saath.voice.command.InterpretedCommand;
import in.saath.voice.command.ResolutionResult;
import in.saath.voice.contact.Contact;
import in.saath.voice.contact.ContactRepository;
import in.saath.voice.permission.PermissionManager;
import in.saath.voice.speech.SpeechRecognizer;
import in.saath.voice.speech.SpeechSynthesisProvider;
import in.saath.voice.accessibility.WhatsAppNavigator;
import java.lang.reflect.Field;
import java.lang.AutoCloseable;
import in.saath.voice.speech.SpeechResultListener;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;
import static org.mockito.Mockito.*;
import static org.junit.Assert.*;
public class VoiceInteractionManagerTest {
    private AutoCloseable permissionMock;
    private AutoCloseable looperMock;
    private AutoCloseable audioMock;
    private AutoCloseable logMock;
    private VoiceInteractionManager manager;
    private Context mockContext;
    private SpeechRecognizer mockRecognizer;
    private CommandParser mockParser;
    private ContactRepository mockRepo;
    private WhatsAppNavigator mockNavigator;
    private SpeechSynthesisProvider mockSynthesis;
    private AudioPlaybackManager mockPlayback;
    @Before
    public void setUp() throws Exception {
        permissionMock = mockStatic(PermissionManager.class);
        when(PermissionManager.hasRecordAudio(any())).thenReturn(true);
        looperMock = mockStatic(Looper.class);
        when(Looper.getMainLooper()).thenReturn(mock(Looper.class));
        audioMock = mockConstruction(AudioPlaybackManager.class, (mock, ctx) -> {
            doNothing().when(mock).play(anyString());
            doNothing().when(mock).stop();
            doNothing().when(mock).release();
            doNothing().when(mock).setListener(any());
            when(mock.getCurrentState()).thenReturn(AudioPlaybackManager.PlaybackState.IDLE);
        });
        mockContext = mock(Context.class);
        AudioManager mockAudioManager = mock(AudioManager.class);
        when(mockContext.getApplicationContext()).thenReturn(mockContext);
        when(mockContext.getSystemService(Context.AUDIO_SERVICE)).thenReturn(mockAudioManager);
        logMock = mockStatic(Log.class);
        when(Log.d(anyString(), anyString())).thenReturn(0);
        mockRecognizer = mock(SpeechRecognizer.class);
        mockParser = mock(CommandParser.class);
        mockRepo = mock(ContactRepository.class);
        mockNavigator = mock(WhatsAppNavigator.class);
        mockSynthesis = mock(SpeechSynthesisProvider.class);
        doAnswer(invocation -> {
            SpeechResultListener listener = invocation.getArgument(1);
            listener.onResult("ok");
            return null;
        }).when(mockSynthesis).synthesize(anyString(), any());
        mockPlayback = mock(AudioPlaybackManager.class);
        VoiceInteractionManager.resetInstance();
        manager = VoiceInteractionManager.getInstance(mockContext, mockRecognizer, mockParser, mockRepo, mockNavigator, mockSynthesis);
        Field f = VoiceInteractionManager.class.getDeclaredField("playbackManager");
        f.setAccessible(true);
        f.set(manager, mockPlayback);
        Field activeField = VoiceInteractionManager.class.getDeclaredField("active");
        activeField.setAccessible(true);
        activeField.set(manager, false);
    }
    @After
    public void tearDown() throws Exception {
        if (permissionMock != null) permissionMock.close();
        if (looperMock != null) looperMock.close();
        if (audioMock != null) audioMock.close();
        if (logMock != null) logMock.close();
        Mockito.reset(mockPlayback, mockRecognizer, mockSynthesis, mockNavigator, mockRepo, mockParser);
    }
    @Test
    public void start_callsOnListening() {
        TestCallback cb = new TestCallback();
        manager.setCallback(cb);
        manager.start();
        assertTrue(cb.onListeningCalled);
    }
    @Test
    public void stop_cleansUpResources() throws Exception {
        Field activeField = VoiceInteractionManager.class.getDeclaredField("active");
        activeField.setAccessible(true);
        activeField.set(manager, true);
        manager.stop();
        verify(mockPlayback).stop();
        verify(mockPlayback).release();
        verify(mockRecognizer, times(2)).stop();
        verify(mockSynthesis, times(2)).stop();
    }
    class TestCallback implements VoiceInteractionManager.InteractionCallback {
        public boolean onListeningCalled = false;
        public boolean onUnderstandingCalled = false;
        public boolean onIdentifyingContactCalled = false;
        public boolean onPerformingActionCalled = false;
        public boolean onSuccessCalled = false;
        public boolean onFailureCalled = false;
        public boolean onCancelledCalled = false;
        @Override public void onListening() { onListeningCalled = true; }
        @Override public void onUnderstanding(String raw) { onUnderstandingCalled = true; }
        @Override public void onIdentifyingContact(String contactName) { onIdentifyingContactCalled = true; }
        @Override public void onPerformingAction() { onPerformingActionCalled = true; }
        @Override public void onSuccess(String result) { onSuccessCalled = true; }
        @Override public void onFailure(String error) { onFailureCalled = true; }
        @Override public void onCancelled() { onCancelledCalled = true; }
    }
}
