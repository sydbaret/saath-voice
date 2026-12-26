package in.saath.voice.future;

import in.saath.voice.backend.BackendClient;
import java.util.concurrent.CompletableFuture;

public class BulbulServiceImpl implements BulbulService {
    private final BackendClient backendClient;

    public BulbulServiceImpl(BackendClient backendClient) {
        this.backendClient = backendClient;
    }

    @Override
    public byte[] synthesize(String text) {
        // Default to Hindi, Priya voice, pace 1.0, WAV
        CompletableFuture<byte[]> future = backendClient.textToSpeechBulbul(text, "hi-IN", "priya", 1.0, "wav", 15000);
        try {
            return future.get();
        } catch (Exception e) {
            throw new RuntimeException("Bulbul synthesis failed: " + e.getMessage(), e);
        }
    }
}
