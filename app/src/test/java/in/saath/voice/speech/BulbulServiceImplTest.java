package in.saath.voice.speech;

import in.saath.voice.backend.BackendClient;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;

import java.io.IOException;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

public class BulbulServiceImplTest {
    private final CompletableFuture<byte[]> response = new CompletableFuture<>();
    private BackendClient client;
    private BulbulServiceImpl service;

    @Before public void setUp() {
        client = Mockito.mock(BackendClient.class);
        service = new BulbulServiceImpl(client);
        when(client.textToSpeechBulbul(eq("hello"), eq("hi-IN"), eq("priya"), eq(1.0), eq("wav"), eq(15000), any()))
                .thenReturn(response);
    }

    @Test public void testSynthesizeReturnsAudio() {
        byte[] expected = AudioFixturesKt.silentWav(800, 16000);
        response.complete(expected);
        assertArrayEquals(expected, service.synthesize("hello"));
    }

    @Test public void configuredLanguageReachesTheBackend() {
        when(client.textToSpeechBulbul(eq("hello"), eq("bn-IN"), eq("priya"), eq(1.0), eq("wav"), eq(15000), any()))
                .thenReturn(response);
        byte[] expected = AudioFixturesKt.silentWav(800, 16000);
        response.complete(expected);
        assertArrayEquals(expected, new BulbulServiceImpl(client, "bn-IN").synthesize("hello"));
    }

    private void checkFailure(Exception cause, SpeechFailure expected) {
        response.completeExceptionally(cause);
        RuntimeException failure = assertThrows(RuntimeException.class, () -> service.synthesize("hello"));
        assertSame(cause, failure.getCause());
        assertEquals(expected, SpeechFailure.from(failure));
    }

    @Test public void testSynthesizeThrowsOnNetworkError() {
        checkFailure(new IOException("Network error"), SpeechFailure.NETWORK);
    }

    @Test public void testSynthesizeThrowsOnInsufficientCredits() {
        checkFailure(new SpeechException(SpeechFailure.CREDITS), SpeechFailure.CREDITS);
    }

    @Test public void testSynthesizeThrowsOnRateLimit() {
        checkFailure(new SpeechException(SpeechFailure.VENDOR_LIMIT), SpeechFailure.VENDOR_LIMIT);
    }

    @Test public void testSynthesizeThrowsOnTimeout() {
        checkFailure(new java.net.SocketTimeoutException(), SpeechFailure.TIMEOUT);
    }

    @Test public void testSynthesizeThrowsOnApiFailure() {
        checkFailure(new RuntimeException("API failure"), SpeechFailure.NETWORK);
    }

    @Test public void cancelledDependencyReachesTheOwner() {
        response.cancel(true);
        CancellationException failure = assertThrows(CancellationException.class, () -> service.synthesize("hello"));
        assertEquals(SpeechFailure.DISCONNECTED, SpeechFailure.from(failure));
    }

    @Test public void interruptedOwnerAlsoCancelsOutstandingBackendWork() {
        try {
            Thread.currentThread().interrupt();
            RuntimeException failure = assertThrows(RuntimeException.class, () -> service.synthesize("hello"));
            assertTrue(response.isCancelled());
            assertTrue(Thread.currentThread().isInterrupted());
            assertEquals(SpeechFailure.DISCONNECTED, SpeechFailure.from(failure));
        } finally {
            Thread.interrupted();
        }
    }
}
