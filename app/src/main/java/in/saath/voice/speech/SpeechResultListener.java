package in.saath.voice.speech;
public interface SpeechResultListener {
    void onResult(String result);
    void onError(String error);
}
