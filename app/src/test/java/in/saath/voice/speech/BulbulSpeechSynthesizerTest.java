package in.saath.voice.speech;

import android.content.Context;
import android.util.Log;
import in.saath.voice.future.BulbulService;
import in.saath.voice.speech.SpeechResultListener;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowLooper;
import org.mockito.Mockito;
import java.io.File;
import java.io.IOException;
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
    private AutoCloseable logMock;
    @Before
    public void setUp() {
        mockContext = RuntimeEnvironment.getApplication();
        logMock = mockStatic(Log.class);
        when(Log.d(anyString(), anyString())).thenReturn(0);
        mockBulbulService = mock(BulbulService.class);
        synthesizer = new BulbulSpeechSynthesizer(mockContext, mockBulbulService);
        listener = mock(SpeechResultListener.class);
    }
    @org.junit.After
    public void tearDown() throws Exception {
        if (logMock != null) logMock.close();
    }
    @Test
    public void synthesize_callsBulbulService() throws Exception {
        byte[] audio = {0x52, 0x49, 0x46, 0x46};
        when(mockBulbulService.synthesize("hello")).thenReturn(audio);
        synthesizer.synthesize("hello", listener);
        Thread.sleep(500);
        verify(mockBulbulService).synthesize("hello");
        verify(listener).onResult(Mockito.anyString());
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
    public void stop_doesNotThrow() {
        synthesizer.stop();
        assertEquals(true, true);
    }
}
