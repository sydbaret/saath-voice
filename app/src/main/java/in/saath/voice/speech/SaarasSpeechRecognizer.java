package in.saath.voice.speech;

import android.content.Context;
import in.saath.voice.backend.BackendClient;
import in.saath.voice.config.SpeechConfiguration;
import in.saath.voice.config.SpeechConfiguration;
import in.saath.voice.diagnostics.DevelopmentDiagnostics;
import java.io.File;
import java.util.concurrent.CompletableFuture;

public class SaarasSpeechRecognizer implements SpeechRecognizer {
    private final Context context;
    private final BackendClient backendClient;
    private final AudioRecorder audioRecorder;
    private SpeechConfiguration getConfig() {
        return SpeechConfiguration.getInstance(context);
    }
    private String model = getConfig().getSaarasModel();
    private String mode = getConfig().getSaarasMode();
    private String language = getConfig().getDefaultLanguage();
    private SpeechResultListener currentListener;
    private boolean isRecording = false;

    public SaarasSpeechRecognizer(Context context, BackendClient backendClient, AudioRecorder audioRecorder) {
        this.context = context.getApplicationContext();
        this.backendClient = backendClient;
        this.audioRecorder = audioRecorder;
    }

    @Override
    public void configure(SpeechConfiguration config) {
        if (config != null) {
            this.language = config.getDefaultLanguage();
        }
    }

    @Override
    public String getProviderName() {
        return "saaras";
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public void setLanguage(String language) {
        this.language = language;
    }

    @Override
    public void startListening(SpeechResultListener listener) {
        this.currentListener = listener;
        isRecording = true;
        audioRecorder.start();
    }

    @Override
    public void stop() {
        if (isRecording) {
            isRecording = false;
            audioRecorder.cancel();
            currentListener = null;
        }
    }

    private void onRecordingComplete(File audioFile) {
        if (!isRecording) return;
        if (audioFile == null || !audioFile.exists() || audioFile.length() == 0) {
            if (currentListener != null) {
                currentListener.onError("Invalid audio: file missing or empty");
            }
            return;
        }
        long start = System.currentTimeMillis();
        CompletableFuture<String> future = backendClient.speechToTextMultipart(audioFile, language, model, mode);
        future.thenAccept(response -> {
            long duration = System.currentTimeMillis() - start;
            DevelopmentDiagnostics.logRecognition(getProviderName(), model, language, duration, true);
            if (audioFile != null && audioFile.exists()) {
                audioFile.delete();
            }
            if (currentListener == null) return;
            try {
                String transcript = extractTranscript(response);
                if (transcript == null || transcript.trim().isEmpty()) {
                    currentListener.onError("Empty transcript");
                } else {
                    currentListener.onResult(transcript);
                }
            } catch (Exception e) {
                currentListener.onError("Malformed response: " + e.getMessage());
            }
        }).exceptionally(ex -> {
            long duration = System.currentTimeMillis() - start;
            DevelopmentDiagnostics.logRecognition(getProviderName(), model, language, duration, false);
            if (currentListener != null) {
                String msg = mapError(ex);
                currentListener.onError(msg);
            }
            return null;
        });
    }

    String extractTranscript(String response) throws Exception {
        if (response == null || response.isEmpty()) {
            throw new Exception("Empty response");
        }
        if (response.startsWith("{")) {
            int start = response.indexOf("\"transcript\":\"");
            if (start >= 0) {
                start += "\"transcript\":\"".length();
                int end = response.indexOf("\"", start);
                if (end >= 0) {
                    return response.substring(start, end);
                }
            }
            int colon = response.indexOf(":");
            if (colon >= 0) {
                start = response.indexOf("\"", colon);
                if (start >= 0) {
                    start++;
                    int end = response.indexOf("\"", start);
                    if (end >= 0) {
                        return response.substring(start, end);
                    }
                }
            }
        }
        return response.trim();
    }

    String mapError(Throwable ex) {
        String msg = ex.getMessage();
        if (msg == null) msg = "";
        if (msg.contains("401") || msg.contains("Unauthorized") || msg.contains("api-subscription-key")) {
            return "Authentication failed";
        }
        if (msg.contains("402") || msg.contains("Insufficient") || msg.contains("credits")) {
            return "Insufficient credits";
        }
        if (msg.contains("429") || msg.contains("Rate limit")) {
            return "Rate limit exceeded";
        }
        if (msg.contains("Timeout") || msg.contains("timed out")) {
            return "Network timeout";
        }
        if (msg.contains("Cancelled")) {
            return "Request cancelled";
        }
        return "Transcription error: " + msg;
    }
}
