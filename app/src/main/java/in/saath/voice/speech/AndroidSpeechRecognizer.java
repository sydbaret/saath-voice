package in.saath.voice.speech;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import in.saath.voice.config.SpeechConfiguration;
import java.util.ArrayList;
import java.util.List;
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
        return true;
    }
    @Override
    public void setLanguage(String language) {
        this.language = language;
    }
    @Override
    public void startListening(SpeechResultListener listener) {
        android.speech.SpeechRecognizer recognizer = android.speech.SpeechRecognizer.createSpeechRecognizer(context);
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
                listener.onError("Speech error: " + error);
            }
            @Override public void onResults(Bundle results) {
                ArrayList<String> matches = results.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                if (matches != null && !matches.isEmpty()) {
                    listener.onResult(matches.get(0));
                } else {
                    listener.onError("No results");
                }
            }
            @Override public void onPartialResults(Bundle partialResults) {}
            @Override public void onEvent(int eventType, Bundle params) {}
        });
        recognizer.startListening(intent);
    }
    @Override
    public void stop() {
        if (lastRecognizer != null) {
            lastRecognizer.cancel();
            lastRecognizer = null;
        }
    }
}
