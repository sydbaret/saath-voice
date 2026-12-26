package in.saath.voice.speech;
public interface SpeechRecognizer extends SpeechRecognitionProvider {
    void startListening(SpeechResultListener listener);
    void stop();
    void setLanguage(String language);
}
