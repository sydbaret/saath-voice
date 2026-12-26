package in.saath.voice.speech;

import android.os.Handler;
import android.os.Looper;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import in.saath.voice.backend.BackendClient;
import in.saath.voice.config.SpeechConfiguration;
import java.io.File;
import java.util.concurrent.CompletableFuture;

public class SaarasSpeechRecognizer implements SpeechRecognizer {
    private final BackendClient backendClient;
    private final AudioRecorder audioRecorder;
    private final Handler main = new Handler(Looper.getMainLooper());
    private SpeechConfiguration config;
    private String language;
    private SpeechResultListener currentListener;
    private CompletableFuture<String> request;

    public SaarasSpeechRecognizer(SpeechConfiguration config, BackendClient backendClient, AudioRecorder audioRecorder) {
        this.backendClient = backendClient;
        this.audioRecorder = audioRecorder;
        configure(config);
    }

    @Override public void configure(SpeechConfiguration config) {
        this.config = config;
        this.language = config.getLanguageCode();
    }

    @Override public String getProviderName() { return "saaras"; }
    @Override public boolean isAvailable() { return true; }
    @Override public void setLanguage(String language) { this.language = language; }

    @Override
    public void startListening(SpeechResultListener listener) {
        stop();
        currentListener = listener;
        audioRecorder.setCallback(new AudioRecorder.Callback() {
            @Override public void onError(String error) {
                if (currentListener != listener) return;
                currentListener = null;
                listener.onError(error);
            }

            @Override public void onRecordingComplete(File file) {
                if (currentListener != listener || !file.exists() || file.length() == 0) {
                    file.delete();
                    onError("Invalid audio: file missing or empty");
                    return;
                }
                transcribe(file, listener);
            }
        });
        audioRecorder.start();
    }

    @Override
    public void stop() {
        if (currentListener != null) {
            currentListener = null;
            audioRecorder.cancel();
        }
        if (request != null) {
            request.cancel(true);
            request = null;
        }
    }

    private void transcribe(File file, SpeechResultListener listener) {
        final String model = config.getSaarasModel();
        final String code = language;
        CompletableFuture<String> future = backendClient.speechToTextMultipart(file, code, model, config.getSaarasMode());
        request = future;
        future.whenComplete((response, error) -> {
            file.delete();
            main.post(() -> {
                if (request != future || currentListener != listener) return;
                request = null;
                currentListener = null;
                if (error != null) {
                    listener.onError(mapError(error));
                    return;
                }
                String transcript;
                try {
                    // Never treat an error payload or metadata as a spoken instruction.
                    JsonObject json = JsonParser.parseString(response).getAsJsonObject();
                    if (json.has("error") || !json.has("transcript")) throw new IllegalArgumentException();
                    transcript = extractTranscript(response).trim();
                } catch (RuntimeException malformed) {
                    listener.onError("Malformed transcription response");
                    return;
                }
                if (transcript.isEmpty()) listener.onError("Empty transcript");
                else listener.onResult(transcript);
            });
        });
    }

    String extractTranscript(String response) {
        if (response == null || response.trim().isEmpty()) throw new IllegalArgumentException("Empty response");
        String value = response.trim();
        if (!value.startsWith("{")) return value;
        JsonObject json = JsonParser.parseString(value).getAsJsonObject();
        return json.has("transcript") ? json.get("transcript").getAsString() : json.get("error").getAsString();
    }

    String mapError(Throwable ex) {
        String msg = ex.getMessage() == null ? "" : ex.getMessage();
        if (msg.contains("401") || msg.contains("Unauthorized") || msg.contains("api-subscription-key")) {
            return "Authentication failed";
        }
        if (msg.contains("402") || msg.contains("Insufficient") || msg.contains("credits")) {
            return "Insufficient credits";
        }
        if (msg.contains("429") || msg.contains("Rate limit")) return "Rate limit exceeded";
        if (msg.contains("Timeout") || msg.contains("timed out")) return "Network timeout";
        if (msg.contains("Cancelled")) return "Request cancelled";
        return "Transcription error: speech service unavailable";
    }
}
