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
    private boolean connected = true;

    @Before
    public void setUp() {
        app = ApplicationProvider.getApplicationContext();
        SpeechConfiguration config = new SpeechConfiguration(app);
        mockBackendClient = mock(BackendClient.class);
        mockAudioRecorder = mock(AudioRecorder.class);
        recognizer = new SaarasSpeechRecognizer(config, mockBackendClient, mockAudioRecorder, () -> connected);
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

    private void assertFailure(CompletableFuture<String> response, SpeechFailure expected) {
        File wav = AudioFixturesKt.inputClip(app);
        SpeechResultListener listener = mock(SpeechResultListener.class);
        recognizer.startListening(listener);
        ArgumentCaptor<AudioRecorder.Callback> callback = ArgumentCaptor.forClass(AudioRecorder.Callback.class);
        verify(mockAudioRecorder, atLeastOnce()).setCallback(callback.capture());
        when(mockBackendClient.speechToTextMultipart(eq(wav), anyString(), anyString(), anyString(), any())).thenReturn(response);
        callback.getValue().onReadyForSpeech();
        callback.getValue().onSpeechStarted();
        callback.getValue().onRecordingComplete(wav);
        shadowOf(Looper.getMainLooper()).idle();
        org.mockito.InOrder order = inOrder(listener);
        order.verify(listener).onReadyForSpeech();
        order.verify(listener).onSpeechStarted();
        order.verify(listener).onTranscribing();
        order.verify(listener).onFailure(expected);
        verifyNoMoreInteractions(listener);
        assertFalse(wav.exists());
    }

    private CompletableFuture<String> failed(Throwable error) {
        CompletableFuture<String> request = new CompletableFuture<>();
        request.completeExceptionally(error);
        return request;
    }

    @Test
    public void neverTreatErrorPayloadAsTranscript() {
        assertFailure(CompletableFuture.completedFuture("{\"error\":\"something\"}"), SpeechFailure.INVALID_RESPONSE);
        assertFailure(CompletableFuture.completedFuture("{\"error\":true,\"transcript\":\"yes\"}"), SpeechFailure.INVALID_RESPONSE);
    }

    @Test
    public void rejectsPlainTextAndBlankTranscripts() {
        assertFailure(CompletableFuture.completedFuture("just a plain transcript"), SpeechFailure.INVALID_RESPONSE);
        assertFailure(CompletableFuture.completedFuture("{\"transcript\":\" \"}"), SpeechFailure.NO_SPEECH);
    }

    @Test
    public void authenticationPromptsForReconnection() {
        assertFailure(failed(new SpeechException(SpeechFailure.RECONNECT)), SpeechFailure.RECONNECT);
        assertFailure(failed(new SpeechException(SpeechFailure.ACCESS)), SpeechFailure.ACCESS);
    }

    @Test
    public void insufficientCredits() {
        assertFailure(failed(new SpeechException(SpeechFailure.CREDITS)), SpeechFailure.CREDITS);
    }

    @Test
    public void rateLimitsRemainDistinct() {
        assertFailure(failed(new SpeechException(SpeechFailure.LOCAL_LIMIT)), SpeechFailure.LOCAL_LIMIT);
        assertFailure(failed(new SpeechException(SpeechFailure.VENDOR_LIMIT)), SpeechFailure.VENDOR_LIMIT);
    }

    @Test
    public void timeout() {
        assertFailure(failed(new java.net.SocketTimeoutException()), SpeechFailure.TIMEOUT);
    }

    @Test
    public void cancelledDependencyDoesNotSilenceLiveOwner() {
        assertFailure(failed(new java.util.concurrent.CancellationException()), SpeechFailure.DISCONNECTED);
    }

    @Test
    public void arbitraryErrorStringsCannotImpersonateStatusCodes() {
        assertFailure(failed(new RuntimeException("401 Unauthorized")), SpeechFailure.NETWORK);
    }

    @Test
    public void lostConnectionBetweenRecordingAndUploadDiscardsClip() {
        SpeechResultListener listener = mock(SpeechResultListener.class);
        recognizer.startListening(listener);
        ArgumentCaptor<AudioRecorder.Callback> callback = ArgumentCaptor.forClass(AudioRecorder.Callback.class);
        verify(mockAudioRecorder).setCallback(callback.capture());
        File wav = AudioFixturesKt.inputClip(app);
        connected = false;
        callback.getValue().onRecordingComplete(wav);
        verify(listener).onFailure(SpeechFailure.DISCONNECTED);
        verifyNoInteractions(mockBackendClient);
        assertFalse(wav.exists());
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
        File wav = AudioFixturesKt.inputClip(app);
        SpeechResultListener listener = mock(SpeechResultListener.class);
        recognizer.setLanguage("bn-IN");
        recognizer.startListening(listener);
        ArgumentCaptor<AudioRecorder.Callback> callback = ArgumentCaptor.forClass(AudioRecorder.Callback.class);
        verify(mockAudioRecorder).setCallback(callback.capture());
        when(mockBackendClient.speechToTextMultipart(eq(wav), eq("bn-IN"), eq("saaras:v4"), eq("transcribe"), any()))
            .thenReturn(CompletableFuture.completedFuture("{\"transcript\": \"খুলে দাও\"}"));
        callback.getValue().onRecordingComplete(wav);
        shadowOf(Looper.getMainLooper()).idle();
        verify(listener).onResult("খুলে দাও");
        assertFalse(wav.exists());
    }

    @Test
    public void cancellationStopsUploadDeletesClipAndSuppressesLateCallbacks() throws Exception {
        File wav = AudioFixturesKt.inputClip(app);
        CompletableFuture<String> request = new CompletableFuture<>();
        when(mockBackendClient.speechToTextMultipart(eq(wav), anyString(), anyString(), anyString(), any())).thenReturn(request);
        SpeechResultListener listener = mock(SpeechResultListener.class);
        recognizer.startListening(listener);
        ArgumentCaptor<AudioRecorder.Callback> callback = ArgumentCaptor.forClass(AudioRecorder.Callback.class);
        verify(mockAudioRecorder).setCallback(callback.capture());
        callback.getValue().onRecordingComplete(wav);
        recognizer.stop();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(request.isCancelled());
        assertFalse(wav.exists());
        verify(listener).onTranscribing();
        verifyNoMoreInteractions(listener);
    }

    @Test
    public void duplicateRecorderCompletionAndLateRecorderErrorCannotResubmitOrDeleteAnActiveUpload() {
        File wav = AudioFixturesKt.inputClip(app);
        File duplicate = AudioFixturesKt.inputClip(app);
        CompletableFuture<String> request = new CompletableFuture<>();
        when(mockBackendClient.speechToTextMultipart(eq(wav), anyString(), anyString(), anyString(), any()))
                .thenReturn(request);
        SpeechResultListener listener = mock(SpeechResultListener.class);
        recognizer.startListening(listener);
        ArgumentCaptor<AudioRecorder.Callback> callback = ArgumentCaptor.forClass(AudioRecorder.Callback.class);
        verify(mockAudioRecorder).setCallback(callback.capture());
        var capture = callback.getValue();
        capture.onRecordingComplete(wav);
        capture.onRecordingComplete(wav);
        capture.onRecordingComplete(duplicate);
        capture.onFailure(SpeechFailure.BUSY);
        assertTrue(wav.exists());
        assertFalse(duplicate.exists());
        request.complete("{\"transcript\":\"yes\"}");
        shadowOf(Looper.getMainLooper()).idle();
        verify(mockBackendClient).speechToTextMultipart(eq(wav), anyString(), anyString(), anyString(), any());
        verifyNoMoreInteractions(mockBackendClient);
        verify(listener).onTranscribing();
        verify(listener).onResult("yes");
        verifyNoMoreInteractions(listener);
        assertFalse(wav.exists());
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
