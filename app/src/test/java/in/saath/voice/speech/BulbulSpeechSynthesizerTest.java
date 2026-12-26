package in.saath.voice.speech;

import android.content.Context;
import in.saath.voice.future.BulbulService;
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
        byte[] audio = {0x52, 0x49, 0x46, 0x46};
        when(mockBulbulService.synthesize("hello")).thenReturn(audio);
        synthesizer.synthesize("hello", listener);
        ArgumentCaptor<String> path = ArgumentCaptor.forClass(String.class);
        verify(listener, timeout(5000)).onResult(path.capture());
        verify(mockBulbulService).synthesize("hello");
        verify(listener).onResult(Mockito.anyString());
        File prompt = new File(path.getValue());
        try {
            assertEquals(mockContext.getCacheDir(), prompt.getParentFile());
            assertArrayEquals(audio, Files.readAllBytes(prompt.toPath()));
        } finally {
            prompt.delete();
        }
    }
    @Test
    public void synthesize_onErrorWhenEmpty() throws Exception {
        when(mockBulbulService.synthesize("hello")).thenReturn(new byte[]{});
        CountDownLatch latch = new CountDownLatch(1);
        doAnswer(invocation -> { latch.countDown(); return null; }).when(listener).onError(Mockito.anyString());
        synthesizer.synthesize("hello", listener);
        assertTrue(latch.await(5, TimeUnit.SECONDS));
        verify(mockBulbulService).synthesize("hello");
        verify(listener).onError(Mockito.anyString());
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
    public void stop_doesNotThrow() {
        synthesizer.stop();
        assertEquals(true, true);
    }
}
