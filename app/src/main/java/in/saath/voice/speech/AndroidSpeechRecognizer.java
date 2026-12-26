package in.saath.voice.speech;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import in.saath.voice.config.SpeechConfiguration;
import in.saath.voice.domain.interaction.RecognitionPolicy;
import java.util.ArrayList;

public class AndroidSpeechRecognizer implements SpeechRecognizer {
    private final Context context;
    private String language = "hi-IN";
    private android.speech.SpeechRecognizer lastRecognizer;
    public AndroidSpeechRecognizer(Context context) {
        this.context = context.getApplicationContext();
    }
    @Override
    public void configure(SpeechConfiguration config) {
        if (config != null) {
            this.language = config.getLanguageCode();
        }
    }
    @Override
    public String getProviderName() {
        return "android";
    }
    @Override
    public boolean isAvailable() {
        return android.speech.SpeechRecognizer.isRecognitionAvailable(context);
    }
    @Override
    public void setLanguage(String language) {
        this.language = language;
    }
    @Override
    public void startListening(SpeechResultListener listener) {
        stop();
        if (!isAvailable()) {
            listener.onFailure(SpeechFailure.UNAVAILABLE);
            return;
        }
        android.speech.SpeechRecognizer recognizer;
        try {
            recognizer = android.speech.SpeechRecognizer.createSpeechRecognizer(context);
        } catch (RuntimeException failure) {
            listener.onFailure(SpeechFailure.UNAVAILABLE);
            return;
        }
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, language);
        lastRecognizer = recognizer;
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        try {
            recognizer.setRecognitionListener(new RecognitionListener() {
                private boolean metering;

                @Override public void onReadyForSpeech(Bundle params) {
                    metering = true;
                    if (lastRecognizer == recognizer) listener.onReadyForSpeech();
                }
                @Override public void onBeginningOfSpeech() {
                    metering = true;
                    if (lastRecognizer == recognizer) listener.onSpeechStarted();
                }
                @Override public void onRmsChanged(float rmsDb) {
                    if (lastRecognizer != recognizer || !metering || !Float.isFinite(rmsDb)) return;
                    // This is an engine-relative indication, not a calibrated sound pressure level.
                    listener.onInputLevel(Math.min(1f, Math.max(0f, rmsDb / 10f)));
                }
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() {
                    metering = false;
                    if (lastRecognizer == recognizer) listener.onTranscribing();
                }
                @Override public void onError(int error) {
                    if (lastRecognizer != recognizer) return;
                    lastRecognizer = null;
                    dispose(recognizer);
                    listener.onFailure(switch (error) {
                        case android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SpeechFailure.PERMISSION;
                        case android.speech.SpeechRecognizer.ERROR_NO_MATCH,
                             android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> SpeechFailure.NO_SPEECH;
                        case android.speech.SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> SpeechFailure.TIMEOUT;
                        case android.speech.SpeechRecognizer.ERROR_NETWORK -> SpeechFailure.NETWORK;
                        case android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> SpeechFailure.BUSY;
                        default -> SpeechFailure.UNAVAILABLE;
                    });
                }
                @Override public void onResults(Bundle results) {
                    if (lastRecognizer != recognizer) return;
                    lastRecognizer = null;
                    dispose(recognizer);
                    ArrayList<String> matches = results == null ? null : results.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                    if (matches != null && !matches.isEmpty() && matches.get(0) != null && !matches.get(0).trim().isEmpty()) {
                        float[] scores = results.getFloatArray(android.speech.SpeechRecognizer.CONFIDENCE_SCORES);
                        if (RecognitionPolicy.uncertain(matches, scores)) listener.onFailure(SpeechFailure.UNCERTAIN);
                        else listener.onResult(matches.get(0));
                    } else {
                        listener.onFailure(SpeechFailure.NO_SPEECH);
                    }
                }
                @Override public void onPartialResults(Bundle partialResults) {}
                @Override public void onEvent(int eventType, Bundle params) {}
            });
            recognizer.startListening(intent);
        } catch (SecurityException failure) {
            stop();
            listener.onFailure(SpeechFailure.PERMISSION);
        } catch (RuntimeException failure) {
            stop();
            listener.onFailure(SpeechFailure.UNAVAILABLE);
        }
    }
    @Override
    public void stop() {
        if (lastRecognizer != null) {
            android.speech.SpeechRecognizer old = lastRecognizer;
            lastRecognizer = null;
            try { old.cancel(); } catch (RuntimeException ignored) { /* Service disconnected. */ }
            dispose(old);
        }
    }

    private static void dispose(android.speech.SpeechRecognizer recognizer) {
        try { recognizer.destroy(); } catch (RuntimeException ignored) { /* No active callback remains. */ }
    }
}
