package in.saath.voice.speech;

import java.io.File;
import java.util.concurrent.CompletableFuture;
import android.os.Looper;
import org.mockito.ArgumentCaptor;
import static org.robolectric.Shadows.shadowOf;
import androidx.test.core.app.ApplicationProvider;
import in.saath.voice.config.SpeechConfiguration;
import in.saath.voice.language.LanguageManager;
import android.content.Context;
import in.saath.voice.backend.BackendClient;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.mockito.Mockito.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SaarasSpeechRecognizerTest {
    private SaarasSpeechRecognizer recognizer;
    private Context app;
    private BackendClient mockBackendClient;
    private AudioRecorder mockAudioRecorder;

    @Before
    public void setUp() {
        app = ApplicationProvider.getApplicationContext();
        SpeechConfiguration config = new SpeechConfiguration(app);
        mockBackendClient = mock(BackendClient.class);
        mockAudioRecorder = mock(AudioRecorder.class);
        recognizer = new SaarasSpeechRecognizer(config, mockBackendClient, mockAudioRecorder);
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
        SpeechConfiguration config = new SpeechConfiguration(ApplicationProvider.getApplicationContext());
        config.setRecognitionProvider("saaras");
        LanguageManager mockLangManager = mock(LanguageManager.class);
        when(mockLangManager.getCurrentCode()).thenReturn("hi");
        SpeechRecognizer provider = SpeechProviderManager.selectRecognitionProvider(app, mockLangManager, config, mockBackendClient, mockAudioRecorder);
        assertTrue(provider instanceof SaarasSpeechRecognizer);
    }

    @Test
    public void recordingIsSubmittedInSelectedLanguageAndDeletedAfterUse() throws Exception {
        File wav = File.createTempFile("recording", ".wav", app.getCacheDir());
        java.nio.file.Files.write(wav.toPath(), new byte[] {1, 2});
        SpeechResultListener listener = mock(SpeechResultListener.class);
        recognizer.setLanguage("bn-IN");
        recognizer.startListening(listener);
        ArgumentCaptor<AudioRecorder.Callback> callback = ArgumentCaptor.forClass(AudioRecorder.Callback.class);
        verify(mockAudioRecorder).setCallback(callback.capture());
        when(mockBackendClient.speechToTextMultipart(wav, "bn-IN", "saaras:v4", "transcribe"))
            .thenReturn(CompletableFuture.completedFuture("{\"transcript\": \"খুলে দাও\"}"));
        callback.getValue().onRecordingComplete(wav);
        shadowOf(Looper.getMainLooper()).idle();
        verify(listener).onResult("খুলে দাও");
        assertFalse(wav.exists());
    }

    @Test
    public void cancellationStopsUploadDeletesClipAndSuppressesLateCallbacks() throws Exception {
        File wav = File.createTempFile("recording", ".wav", app.getCacheDir());
        java.nio.file.Files.write(wav.toPath(), new byte[] {1, 2});
        CompletableFuture<String> request = new CompletableFuture<>();
        when(mockBackendClient.speechToTextMultipart(eq(wav), anyString(), anyString(), anyString())).thenReturn(request);
        SpeechResultListener listener = mock(SpeechResultListener.class);
        recognizer.startListening(listener);
        ArgumentCaptor<AudioRecorder.Callback> callback = ArgumentCaptor.forClass(AudioRecorder.Callback.class);
        verify(mockAudioRecorder).setCallback(callback.capture());
        callback.getValue().onRecordingComplete(wav);
        recognizer.stop();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(request.isCancelled());
        assertFalse(wav.exists());
        verifyNoInteractions(listener);
    }

    @Test
    public void languageNeverAccumulatesDuplicateRegionCodes() {
        SpeechConfiguration config = new SpeechConfiguration(app);
        config.setLanguageCode("bn-IN");
        assertEquals("bn-IN", config.getLanguageCode());
        config.setLanguageCode("hi");
        assertEquals("hi-IN", config.getLanguageCode());
    }
}
