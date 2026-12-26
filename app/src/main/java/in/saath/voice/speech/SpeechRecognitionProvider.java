package in.saath.voice.speech;

import in.saath.voice.config.SpeechConfiguration;

public interface SpeechRecognitionProvider {
    String getProviderName();
    boolean isAvailable();
    void configure(in.saath.voice.config.SpeechConfiguration config);
}
