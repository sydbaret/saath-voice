package in.saath.voice.future;

import in.saath.voice.backend.BackendClient;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

import static org.junit.Assert.*;
import static org.mockito.Mockito.when;

public class BulbulServiceImplTest {
    private BackendClient mockClient;
    private BulbulServiceImpl service;

    @Before
    public void setUp() {
        mockClient = Mockito.mock(BackendClient.class);
        service = new BulbulServiceImpl(mockClient);
    }

    @Test
    public void testSynthesizeReturnsAudio() throws ExecutionException, InterruptedException {
        byte[] expected = new byte[] { 0x52, 0x49, 45, 0x46 };
        CompletableFuture<byte[]> future = CompletableFuture.completedFuture(expected);
        when(mockClient.textToSpeechBulbul(Mockito.anyString(), Mockito.anyString(), Mockito.anyString(), Mockito.anyDouble(), Mockito.anyString(), Mockito.anyInt())).thenReturn(future);

        byte[] result = service.synthesize("hello");

        assertArrayEquals(expected, result);
    }

    @Test(expected = RuntimeException.class)
    public void testSynthesizeThrowsOnNetworkError() throws ExecutionException, InterruptedException {
        CompletableFuture<byte[]> future = new CompletableFuture<>();
        future.completeExceptionally(new RuntimeException("Network error"));
        when(mockClient.textToSpeechBulbul(Mockito.anyString(), Mockito.anyString(), Mockito.anyString(), Mockito.anyDouble(), Mockito.anyString(), Mockito.anyInt())).thenReturn(future);

        service.synthesize("hello");
    }

    @Test(expected = RuntimeException.class)
    public void testSynthesizeThrowsOnInsufficientCredits() throws ExecutionException, InterruptedException {
        CompletableFuture<byte[]> future = new CompletableFuture<>();
        future.completeExceptionally(new RuntimeException("402 Insufficient credits"));
        when(mockClient.textToSpeechBulbul(Mockito.anyString(), Mockito.anyString(), Mockito.anyString(), Mockito.anyDouble(), Mockito.anyString(), Mockito.anyInt())).thenReturn(future);

        service.synthesize("hello");
    }

    @Test(expected = RuntimeException.class)
    public void testSynthesizeThrowsOnRateLimit() throws ExecutionException, InterruptedException {
        CompletableFuture<byte[]> future = new CompletableFuture<>();
        future.completeExceptionally(new RuntimeException("429 Rate limit"));
        when(mockClient.textToSpeechBulbul(Mockito.anyString(), Mockito.anyString(), Mockito.anyString(), Mockito.anyDouble(), Mockito.anyString(), Mockito.anyInt())).thenReturn(future);

        service.synthesize("hello");
    }

    @Test(expected = RuntimeException.class)
    public void testSynthesizeThrowsOnTimeout() throws ExecutionException, InterruptedException {
        CompletableFuture<byte[]> future = new CompletableFuture<>();
        future.completeExceptionally(new RuntimeException("Connection timed out"));
        when(mockClient.textToSpeechBulbul(Mockito.anyString(), Mockito.anyString(), Mockito.anyString(), Mockito.anyDouble(), Mockito.anyString(), Mockito.anyInt())).thenReturn(future);

        service.synthesize("hello");
    }

    @Test(expected = RuntimeException.class)
    public void testSynthesizeThrowsOnApiFailure() throws ExecutionException, InterruptedException {
        CompletableFuture<byte[]> future = new CompletableFuture<>();
        future.completeExceptionally(new RuntimeException("API failure"));
        when(mockClient.textToSpeechBulbul(Mockito.anyString(), Mockito.anyString(), Mockito.anyString(), Mockito.anyDouble(), Mockito.anyString(), Mockito.anyInt())).thenReturn(future);

        service.synthesize("hello");
    }
}
