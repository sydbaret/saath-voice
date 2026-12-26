package in.saath.voice.speech;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import in.saath.voice.config.SpeechConfiguration;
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
            listener.onError("No speech recognition service is installed.");
            return;
        }
        android.speech.SpeechRecognizer recognizer;
        try {
            recognizer = android.speech.SpeechRecognizer.createSpeechRecognizer(context);
        } catch (RuntimeException failure) {
            listener.onError("Speech recognition is unavailable.");
            return;
        }
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, language);
        lastRecognizer = recognizer;
        recognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle params) {}
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float rmsDb) {}
            @Override public void onBufferReceived(byte[] buffer) {}
            @Override public void onEndOfSpeech() {}
            @Override public void onError(int error) {
                if (lastRecognizer != recognizer) return;
                lastRecognizer = null;
                recognizer.destroy();
                listener.onError("Speech error: " + error);
            }
            @Override public void onResults(Bundle results) {
                if (lastRecognizer != recognizer) return;
                lastRecognizer = null;
                recognizer.destroy();
                ArrayList<String> matches = results.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                if (matches != null && !matches.isEmpty() && matches.get(0) != null && !matches.get(0).trim().isEmpty()) {
                    listener.onResult(matches.get(0));
                } else {
                    listener.onError("No results");
                }
            }
            @Override public void onPartialResults(Bundle partialResults) {}
            @Override public void onEvent(int eventType, Bundle params) {}
        });
        try {
            recognizer.startListening(intent);
        } catch (RuntimeException failure) {
            stop();
            listener.onError("Speech recognition is unavailable.");
        }
    }
    @Override
    public void stop() {
        if (lastRecognizer != null) {
            android.speech.SpeechRecognizer old = lastRecognizer;
            lastRecognizer = null;
            old.cancel();
            old.destroy();
        }
    }
}
