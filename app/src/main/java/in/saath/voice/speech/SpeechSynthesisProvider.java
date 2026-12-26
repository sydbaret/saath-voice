package in.saath.voice.speech;
public interface SpeechSynthesisProvider {
    String getProviderName();
    boolean isAvailable();
    void synthesize(String text, SpeechResultListener listener);
    void stop();
}
