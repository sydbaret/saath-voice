package in.saath.voice.speech;

public class SpeechConfiguration {
    private String languageCode = "hi-IN";
    private String recognitionProvider = "android";
    private String synthesisProvider = "none";
    private String synthesisSpeaker = "priya";
    private double synthesisPace = 1.0;
    private String synthesisOutputFormat = "wav";
    private int synthesisTimeoutMs = 15000;

    public String getLanguageCode() {
        return languageCode;
    }

    public void setLanguageCode(String languageCode) {
        this.languageCode = languageCode;
    }

    public String getRecognitionProvider() {
        return recognitionProvider;
    }

    public void setRecognitionProvider(String recognitionProvider) {
        this.recognitionProvider = recognitionProvider;
    }

    public String getSynthesisProvider() {
        return synthesisProvider;
    }

    public void setSynthesisProvider(String synthesisProvider) {
        this.synthesisProvider = synthesisProvider;
    }

    public String getSynthesisSpeaker() {
        return synthesisSpeaker;
    }

    public void setSynthesisSpeaker(String synthesisSpeaker) {
        this.synthesisSpeaker = synthesisSpeaker;
    }

    public double getSynthesisPace() {
        return synthesisPace;
    }

    public void setSynthesisPace(double synthesisPace) {
        this.synthesisPace = synthesisPace;
    }

    public String getSynthesisOutputFormat() {
        return synthesisOutputFormat;
    }

    public void setSynthesisOutputFormat(String synthesisOutputFormat) {
        this.synthesisOutputFormat = synthesisOutputFormat;
    }

    public int getSynthesisTimeoutMs() {
        return synthesisTimeoutMs;
    }

    public void setSynthesisTimeoutMs(int synthesisTimeoutMs) {
        this.synthesisTimeoutMs = synthesisTimeoutMs;
    }
}
