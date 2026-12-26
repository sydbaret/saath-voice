package in.saath.voice.speech;
public class NoOpSpeechSynthesizer implements SpeechSynthesisProvider {
    @Override
    public String getProviderName() {
        return "none";
    }
    @Override
    public boolean isAvailable() {
        return false;
    }
    @Override
    public void synthesize(String text, SpeechResultListener listener) {
        throw new UnsupportedOperationException("Speech synthesis not configured");
    }
    @Override
    public void stop() {
        // no-op
    }
}
