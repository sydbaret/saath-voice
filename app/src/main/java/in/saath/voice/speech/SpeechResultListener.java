package in.saath.voice.speech;

public interface SpeechResultListener {
    void onResult(String result);
    void onError(String error);

    default void onReadyForSpeech() {}
    default void onSpeechStarted() {}
    default void onTranscribing() {}
    default void onFailure(SpeechFailure failure) {
        onError(failure.name());
    }
}
