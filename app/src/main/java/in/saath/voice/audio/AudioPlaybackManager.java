package in.saath.voice.audio;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import in.saath.voice.speech.SpeechAudio;
import java.io.File;
import java.io.IOException;

/** Owned by a voice session and called on the main thread. Each play owns one player and file. */
public class AudioPlaybackManager {
    public enum PlaybackState {
        IDLE, LISTENING, PROCESSING, SPEAKING, WAITING_FOR_RESPONSE,
        COMPLETED, CANCELLED, ERROR
    }

    public interface PlaybackStateListener {
        void onStateChanged(@NonNull PlaybackState state);
        void onPlaybackCompleted();
        void onPlaybackError(@NonNull String error);
    }

    private final AudioManager audioManager;
    private final Context app;
    private MediaPlayer player;
    private AudioFocusRequest focus;
    private boolean started;
    private PlaybackState currentState = PlaybackState.IDLE;
    private PlaybackStateListener listener;
    private File audio;

    public AudioPlaybackManager(@NonNull Context context) {
        app = context.getApplicationContext();
        audioManager = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
    }

    public void setListener(@Nullable PlaybackStateListener listener) {
        this.listener = listener;
        if (listener != null && currentState != PlaybackState.IDLE) listener.onStateChanged(currentState);
    }

    public PlaybackState getCurrentState() { return currentState; }

    public void play(@NonNull String audioFilePath) {
        stop();
        File input = new File(audioFilePath);
        if (!SpeechAudio.owns(app, input)) {
            // A cache eviction may have removed a previously registered prompt.
            SpeechAudio.delete(app, input);
            fail("Audio file not found");
            return;
        }
        audio = input;
        if (input.length() <= 44) {
            fail("Audio file is incomplete");
            return;
        }
        try {
            MediaPlayer next = new MediaPlayer();
            player = next;
            AudioAttributes attributes = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build();
            next.setAudioAttributes(attributes);
            next.setDataSource(audio.getAbsolutePath());
            next.setOnCompletionListener(mp -> {
                if (player != mp) return;
                if (!started || muted()) {
                    fail("Audio playback unavailable");
                    return;
                }
                cleanup();
                setState(PlaybackState.COMPLETED);
                if (listener != null) listener.onPlaybackCompleted();
            });
            next.setOnErrorListener((mp, what, extra) -> {
                if (player == mp) fail("Audio playback failed");
                return true;
            });
            next.setOnPreparedListener(mp -> {
                if (player != mp || focus != null) return;
                try {
                    focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                            .setAudioAttributes(attributes)
                            .setOnAudioFocusChangeListener(change -> {
                                if (player == mp && change < 0) fail("Audio playback interrupted");
                            }).build();
                    int grant = audioManager.requestAudioFocus(focus);
                    if (player != mp) return;
                    if (grant != AudioManager.AUDIOFOCUS_REQUEST_GRANTED || muted()) {
                        fail("Audio focus denied");
                        return;
                    }
                    mp.start();
                    started = player == mp;
                } catch (RuntimeException error) {
                    fail("Audio playback unavailable");
                }
            });
            next.prepareAsync();
            setState(PlaybackState.SPEAKING);
        } catch (IOException | RuntimeException failure) {
            fail("Audio playback unavailable");
        }
    }

    public void stop() {
        if (player == null) return;
        cleanup();
        setState(PlaybackState.CANCELLED);
    }

    public void release() {
        cleanup();
        setState(PlaybackState.IDLE);
        listener = null;
    }

    private boolean muted() {
        try {
            return audioManager.isStreamMute(AudioManager.STREAM_MUSIC)
                || audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) == 0;
        } catch (RuntimeException disconnected) {
            return true;
        }
    }

    private void cleanup() {
        MediaPlayer old = player;
        AudioFocusRequest oldFocus = focus;
        File previous = audio;
        player = null;
        started = false;
        focus = null;
        audio = null;
        try {
            if (old != null) old.release();
        } catch (RuntimeException unavailable) {
            // A failed media service must not prevent focus and file cleanup.
        }
        try {
            if (oldFocus != null) audioManager.abandonAudioFocusRequest(oldFocus);
        } catch (RuntimeException unavailable) {
            // The audio service may already be gone.
        }
        if (previous != null) SpeechAudio.discard(previous);
    }

    private void fail(String message) {
        cleanup();
        setState(PlaybackState.ERROR);
        if (listener != null) listener.onPlaybackError(message);
    }

    private void setState(PlaybackState next) {
        currentState = next;
        if (listener != null) listener.onStateChanged(next);
    }
}
