package in.saath.voice.speech;
import android.content.Context;
import in.saath.voice.backend.BackendClient;
import in.saath.voice.config.SpeechConfiguration;
import in.saath.voice.language.LanguageManager;
import java.io.File;
public class SpeechProviderManager {
    public static SpeechRecognizer selectRecognitionProvider(Context context, LanguageManager languageManager) {
        return selectRecognitionProvider(context, languageManager, null, null, null);
    }
    public static SpeechRecognizer selectRecognitionProvider(Context context, LanguageManager languageManager, in.saath.voice.config.SpeechConfiguration config, BackendClient client, AudioRecorder recorder) {
        if (config == null) {
            config = SpeechConfiguration.getInstance(context);
        }
        String code = languageManager.getCurrentCode();
        config.setLanguageCode(code + "-IN");
        if ("android".equals(config.getRecognitionProvider())) {
            AndroidSpeechRecognizer provider = new AndroidSpeechRecognizer(context);
            provider.configure(config);
            return provider;
        }
        if ("saaras".equals(config.getRecognitionProvider())) {
            if (client == null) {
                client = new BackendClient(context);
            }
            if (recorder == null) {
                recorder = new AudioRecorder(context, new AudioRecorder.Callback() {
                    @Override public void onStatus(String status) {}
                    @Override public void onRecordingComplete(File file) {}
                    @Override public void onError(String error) {}
                });
            }
            return new SaarasSpeechRecognizer(context, client, recorder);
        }
        throw new IllegalStateException("Unknown recognition provider: " + config.getRecognitionProvider());
    }
    public static SpeechSynthesisProvider selectSynthesisProvider(Context context, BackendClient client) {
        in.saath.voice.speech.SpeechConfiguration config = new in.saath.voice.speech.SpeechConfiguration();
        if ("none".equals(config.getSynthesisProvider())) {
            return new NoOpSpeechSynthesizer();
        }
        if ("bulbul".equals(config.getSynthesisProvider())) {
            in.saath.voice.future.BulbulService bulbulService = new in.saath.voice.future.BulbulServiceImpl(client);
            return new BulbulSpeechSynthesizer(context, bulbulService);
        }
        throw new IllegalStateException("Unknown synthesis provider: " + config.getSynthesisProvider());
    }
    public static SpeechSynthesisProvider selectSynthesisProvider(Context context) {
        BackendClient client = new BackendClient(context);
        return selectSynthesisProvider(context, client);
    }
}
