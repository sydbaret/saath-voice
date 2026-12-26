package in.saath.voice.speech;

import java.io.File;
import androidx.test.core.app.ApplicationProvider;
import in.saath.voice.config.SpeechConfiguration;
import in.saath.voice.language.LanguageManager;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import in.saath.voice.backend.BackendClient;
import in.saath.voice.permission.PermissionManager;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.RuntimeEnvironment;
import org.mockito.Mockito;
import static org.mockito.Mockito.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SaarasSpeechRecognizerTest {
    private SaarasSpeechRecognizer recognizer;
    private Context mockContext;
    private BackendClient mockBackendClient;
    private AudioRecorder mockAudioRecorder;

    @Before
    public void setUp() {
        SharedPreferences.Editor mockEditor = mock(SharedPreferences.Editor.class);
        when(mockEditor.putString(anyString(), anyString())).thenReturn(mockEditor);
        when(mockEditor.putInt(anyString(), anyInt())).thenReturn(mockEditor);
        when(mockEditor.putLong(anyString(), anyLong())).thenReturn(mockEditor);
        when(mockEditor.putBoolean(anyString(), anyBoolean())).thenReturn(mockEditor);
        when(mockEditor.remove(anyString())).thenReturn(mockEditor);
        when(mockEditor.clear()).thenReturn(mockEditor);
        doNothing().when(mockEditor).apply();
        when(mockEditor.commit()).thenReturn(true);

        SharedPreferences mockPrefs = mock(SharedPreferences.class);
        when(mockPrefs.getString(anyString(), anyString())).thenReturn("");
        when(mockPrefs.getInt(anyString(), anyInt())).thenReturn(0);
        when(mockPrefs.getBoolean(anyString(), anyBoolean())).thenReturn(false);
        when(mockPrefs.contains(anyString())).thenReturn(false);
        when(mockPrefs.edit()).thenReturn(mockEditor);
        doNothing().when(mockPrefs).registerOnSharedPreferenceChangeListener(any());
        doNothing().when(mockPrefs).unregisterOnSharedPreferenceChangeListener(any());

        SpeechConfiguration.getInstance(ApplicationProvider.getApplicationContext());

        mockContext = mock(Context.class);
        when(mockContext.getApplicationContext()).thenReturn(mockContext);
        when(mockContext.getSharedPreferences(anyString(), anyInt())).thenReturn(mockPrefs);

        mockBackendClient = mock(BackendClient.class);
        mockAudioRecorder = mock(AudioRecorder.class);
        recognizer = new SaarasSpeechRecognizer(mockContext, mockBackendClient, mockAudioRecorder);
    }

    @Test
    public void startListening_callsAudioRecorderStart() {
        recognizer.startListening(new SpeechResultListener() {
            @Override public void onResult(String r) {}
            @Override public void onError(String e) {}
        });
        verify(mockAudioRecorder).start();
    }

    @Test
    public void stop_callsAudioRecorderCancel() {
        recognizer.startListening(new SpeechResultListener() {
            @Override public void onResult(String r) {}
            @Override public void onError(String e) {}
        });
        recognizer.stop();
        verify(mockAudioRecorder).cancel();
    }

    @Test
    public void extractTranscript_jsonSuccess() throws Exception {
        String resp = "{\"transcript\":\"hello world\"}";
        String t = recognizer.extractTranscript(resp);
        assertEquals("hello world", t);
    }

    @Test
    public void extractTranscript_fallbackQuoted() throws Exception {
        String resp = "{\"error\":\"something\"}";
        String t = recognizer.extractTranscript(resp);
        assertEquals("something", t);
    }

    @Test
    public void extractTranscript_plainText() throws Exception {
        String resp = "just a plain transcript";
        String t = recognizer.extractTranscript(resp);
        assertEquals("just a plain transcript", t);
    }

    @Test
    public void mapError_authentication() {
        assertEquals("Authentication failed", recognizer.mapError(new RuntimeException("401 Unauthorized")));
    }

    @Test
    public void mapError_insufficientCredits() {
        assertEquals("Insufficient credits", recognizer.mapError(new RuntimeException("402 Insufficient credits")));
    }

    @Test
    public void mapError_rateLimit() {
        assertEquals("Rate limit exceeded", recognizer.mapError(new RuntimeException("429 Rate limit")));
    }

    @Test
    public void mapError_timeout() {
        assertEquals("Network timeout", recognizer.mapError(new RuntimeException("Connection timed out")));
    }

    @Test
    public void mapError_cancelled() {
        assertEquals("Request cancelled", recognizer.mapError(new RuntimeException("Cancelled")));
    }

    @Test
    public void mapError_generic() {
        String out = recognizer.mapError(new RuntimeException("boom"));
        assertTrue(out.startsWith("Transcription error: "));
    }

    @Test
    public void speechProviderManager_selectsSaaras() {
        in.saath.voice.config.SpeechConfiguration config = in.saath.voice.config.SpeechConfiguration.getInstance(mockContext);
        config.setRecognitionProvider("saaras");
        LanguageManager mockLangManager = mock(LanguageManager.class);
        when(mockLangManager.getCurrentCode()).thenReturn("hi");
        SpeechRecognizer provider = SpeechProviderManager.selectRecognitionProvider(mockContext, mockLangManager, config, mockBackendClient, mockAudioRecorder);
        assertTrue(provider instanceof SaarasSpeechRecognizer);
    }
}
