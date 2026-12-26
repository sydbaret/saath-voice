package in.saath.voice.speech;

import in.saath.voice.backend.BackendClient;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.function.BooleanSupplier;

public class BulbulServiceImpl implements BulbulService {
    private final BackendClient backendClient;
    private final String language;
    private final BooleanSupplier sessionCurrent;

    public BulbulServiceImpl(BackendClient backendClient) {
        this(backendClient, "hi-IN");
    }

    public BulbulServiceImpl(BackendClient backendClient, String language) {
        this(backendClient, language, () -> true);
    }

    public BulbulServiceImpl(BackendClient backendClient, String language, BooleanSupplier sessionCurrent) {
        this.backendClient = backendClient;
        this.language = language;
        this.sessionCurrent = sessionCurrent;
    }

    @Override public byte[] synthesize(String text) {
        CompletableFuture<byte[]> future = backendClient.textToSpeechBulbul(
                text, language, "priya", 1.0, "wav", 15000, sessionCurrent);
        try {
            return future.get();
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new RuntimeException("Synthesis cancelled", e);
        } catch (ExecutionException e) {
            throw new RuntimeException("Bulbul synthesis failed", e.getCause());
        }
    }
}
