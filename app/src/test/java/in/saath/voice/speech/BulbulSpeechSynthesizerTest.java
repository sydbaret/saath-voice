package in.saath.voice.speech;

import android.content.Context;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.mockito.Mockito;
import java.io.File;
import java.nio.file.Files;
import org.mockito.ArgumentCaptor;
import static org.junit.Assert.assertArrayEquals;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.*;
@RunWith(RobolectricTestRunner.class)
public class BulbulSpeechSynthesizerTest {
    private Context mockContext;
    private BulbulService mockBulbulService;
    private BulbulSpeechSynthesizer synthesizer;
    private SpeechResultListener listener;
    @Before
    public void setUp() {
        mockContext = RuntimeEnvironment.getApplication();
        mockBulbulService = mock(BulbulService.class);
        synthesizer = new BulbulSpeechSynthesizer(mockContext, mockBulbulService);
        listener = mock(SpeechResultListener.class);
    }
    @org.junit.After
    public void tearDown() {
        synthesizer.stop();
    }
    @Test
    public void synthesize_callsBulbulService() throws Exception {
        byte[] audio = AudioFixturesKt.promptWav();
        when(mockBulbulService.synthesize("hello")).thenReturn(audio);
        synthesizer.synthesize("hello", listener);
        ArgumentCaptor<String> path = ArgumentCaptor.forClass(String.class);
        verify(listener, timeout(5000)).onResult(path.capture());
        verify(mockBulbulService).synthesize("hello");
        verify(listener).onResult(Mockito.anyString());
        File prompt = new File(path.getValue());
        try {
            assertTrue(SpeechAudio.owns(mockContext, prompt));
            assertEquals(new File(mockContext.getCacheDir(), "speech"), prompt.getParentFile());
            assertArrayEquals(audio, Files.readAllBytes(prompt.toPath()));
        } finally {
            SpeechAudio.discard(prompt);
        }
    }
    @Test
    public void silentPcmIsNotASpokenPrompt() {
        when(mockBulbulService.synthesize("hello")).thenReturn(AudioFixturesKt.silentWav(800, 16000));
        synthesizer.synthesize("hello", listener);
        verify(listener, timeout(5000)).onFailure(SpeechFailure.INVALID_RESPONSE);
        verifyNoMoreInteractions(listener);
    }
    @Test
    public void synthesize_onErrorWhenEmpty() throws Exception {
        when(mockBulbulService.synthesize("hello")).thenReturn(new byte[]{});
        CountDownLatch latch = new CountDownLatch(1);
        doAnswer(invocation -> { latch.countDown(); return null; }).when(listener).onFailure(SpeechFailure.INVALID_RESPONSE);
        synthesizer.synthesize("hello", listener);
        assertTrue(latch.await(5, TimeUnit.SECONDS));
        verify(mockBulbulService).synthesize("hello");
        verify(listener).onFailure(SpeechFailure.INVALID_RESPONSE);
    }
    @Test
    public void stoppingCancelsSynthesisWithoutPostingStaleAudio() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch interrupted = new CountDownLatch(1);
        when(mockBulbulService.synthesize("hello")).thenAnswer(invocation -> {
            started.countDown();
            try {
                new CountDownLatch(1).await(5, TimeUnit.SECONDS);
            } catch (InterruptedException cancelled) {
                interrupted.countDown();
                throw cancelled;
            }
            return new byte[] {1};
        });
        synthesizer.synthesize("hello", listener);
        assertTrue(started.await(5, TimeUnit.SECONDS));
        synthesizer.stop();
        assertTrue(interrupted.await(5, TimeUnit.SECONDS));
        verifyNoInteractions(listener);
    }

    @Test
    public void repeatedStopIsIdempotentAndDoesNotContactProvider() {
        synthesizer.stop();
        synthesizer.stop();
        verifyNoInteractions(listener, mockBulbulService);
    }

    @Test
    public void cancelledBackendFutureReportsDependencyFailureOnce() {
        when(mockBulbulService.synthesize("hello")).thenThrow(new java.util.concurrent.CancellationException());
        synthesizer.synthesize("hello", listener);
        verify(listener, timeout(5000)).onFailure(SpeechFailure.DISCONNECTED);
        verifyNoMoreInteractions(listener);
    }

    @Test
    public void sessionLostDuringHandoffDiscardsPendingAudio() {
        java.util.concurrent.atomic.AtomicBoolean live = new java.util.concurrent.atomic.AtomicBoolean(true);
        synthesizer = new BulbulSpeechSynthesizer(mockContext, mockBulbulService, live::get);
        when(mockBulbulService.synthesize("hello")).thenAnswer(invocation -> {
            live.set(false);
            return AudioFixturesKt.silentWav(800, 16000);
        });
        synthesizer.synthesize("hello", listener);
        verify(listener, timeout(5000)).onFailure(SpeechFailure.DISCONNECTED);
        verifyNoMoreInteractions(listener);
    }
}
