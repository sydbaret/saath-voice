package in.saath.voice.speech;

import android.os.Handler;
import android.os.Looper;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import in.saath.voice.backend.BackendClient;
import in.saath.voice.config.SpeechConfiguration;
import java.io.File;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

public class SaarasSpeechRecognizer implements SpeechRecognizer {
    private final BackendClient backendClient;
    private final AudioRecorder audioRecorder;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final BooleanSupplier sessionCurrent;
    private SpeechConfiguration config;
    private String language;
    private SpeechResultListener currentListener;
    private CompletableFuture<String> request;
    private long generation;

    public SaarasSpeechRecognizer(SpeechConfiguration config, BackendClient backendClient, AudioRecorder audioRecorder,
                                  BooleanSupplier sessionCurrent) {
        this.backendClient = backendClient;
        this.audioRecorder = audioRecorder;
        this.sessionCurrent = sessionCurrent;
        configure(config);
    }

    @Override public void configure(SpeechConfiguration config) {
        this.config = config;
        this.language = config.getLanguageCode();
    }

    @Override public String getProviderName() { return "saaras"; }
    @Override public boolean isAvailable() { return sessionCurrent.getAsBoolean(); }
    @Override public void setLanguage(String language) { this.language = language; }

    @Override
    public void startListening(SpeechResultListener listener) {
        stop();
        if (!isAvailable()) {
            listener.onFailure(SpeechFailure.DISCONNECTED);
            return;
        }
        long turn = generation;
        currentListener = listener;
        audioRecorder.setCallback(new AudioRecorder.Callback() {
            private File submitted;

            @Override public void onReadyForSpeech() {
                if (submitted == null && turn == generation && currentListener != null) listener.onReadyForSpeech();
            }

            @Override public void onInputLevel(float level) {
                if (submitted == null && turn == generation && currentListener != null && isAvailable()) {
                    listener.onInputLevel(level);
                }
            }

            @Override public void onSpeechStarted() {
                if (submitted == null && turn == generation && currentListener != null) listener.onSpeechStarted();
            }

            @Override public void onFailure(SpeechFailure failure) {
                if (submitted != null || turn != generation || currentListener == null) return;
                currentListener = null;
                listener.onFailure(failure);
            }

            @Override public void onRecordingComplete(File file) {
                // Only one capture can be submitted. A repeated callback for the same
                // file must not remove a clip still being streamed by the first upload.
                if (submitted != null) {
                    if (!submitted.equals(file)) SpeechAudio.discard(file);
                    return;
                }
                if (turn != generation || currentListener == null || !isAvailable()) {
                    SpeechAudio.discard(file);
                    onFailure(SpeechFailure.DISCONNECTED);
                    return;
                }
                if (!file.isFile() || file.length() <= 44) {
                    SpeechAudio.discard(file);
                    onFailure(SpeechFailure.INVALID_RESPONSE);
                    return;
                }
                submitted = file;
                listener.onTranscribing();
                if (turn != generation || !isAvailable()) {
                    SpeechAudio.discard(file);
                    submitted = null;
                    onFailure(SpeechFailure.DISCONNECTED);
                    return;
                }
                transcribe(file, listener, turn);
            }
        });
        audioRecorder.start();
    }

    @Override
    public void stop() {
        generation++;
        if (currentListener != null) {
            currentListener = null;
            audioRecorder.cancel();
        }
        if (request != null) {
            request.cancel(true);
            request = null;
        }
        main.removeCallbacksAndMessages(null);
    }

    private void transcribe(File file, SpeechResultListener listener, long turn) {
        CompletableFuture<String> future;
        try {
            future = backendClient.speechToTextMultipart(
                file, language, config.getSaarasModel(), config.getSaarasMode(), sessionCurrent);
        } catch (RuntimeException failure) {
            SpeechAudio.discard(file);
            currentListener = null;
            listener.onFailure(SpeechFailure.from(failure));
            return;
        }
        request = future;
        future.whenComplete((response, error) -> {
            SpeechAudio.discard(file);
            main.post(() -> {
                if (request != future || turn != generation || currentListener == null) return;
                request = null;
                currentListener = null;
                if (error != null) {
                    listener.onFailure(SpeechFailure.from(error));
                } else if (!isAvailable()) {
                    listener.onFailure(SpeechFailure.DISCONNECTED);
                } else {
                    String transcript;
                    try {
                        transcript = extractTranscript(response);
                    } catch (RuntimeException malformed) {
                        listener.onFailure(SpeechFailure.INVALID_RESPONSE);
                        return;
                    }
                    if (transcript.isEmpty()) listener.onFailure(SpeechFailure.NO_SPEECH);
                    else listener.onResult(transcript);
                }
            });
        });
    }

    String extractTranscript(String response) {
        JsonObject payload = JsonParser.parseString(response).getAsJsonObject();
        JsonElement transcript = payload.get("transcript");
        if (payload.has("error") || transcript == null || !transcript.isJsonPrimitive()
                || !transcript.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("Invalid transcription");
        }
        return transcript.getAsString().trim();
    }
}
