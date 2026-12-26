package in.saath.voice.audio;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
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
    private final File cache;
    private MediaPlayer player;
    private AudioFocusRequest focus;
    private PlaybackState currentState = PlaybackState.IDLE;
    private PlaybackStateListener listener;
    private File audio;

    public AudioPlaybackManager(@NonNull Context context) {
        cache = context.getApplicationContext().getCacheDir();
        audioManager = (AudioManager) context.getApplicationContext().getSystemService(Context.AUDIO_SERVICE);
    }

    public void setListener(@Nullable PlaybackStateListener listener) {
        this.listener = listener;
        if (listener != null && currentState != PlaybackState.IDLE) listener.onStateChanged(currentState);
    }

    public PlaybackState getCurrentState() { return currentState; }

    public void play(@NonNull String audioFilePath) {
        stop();
        File input = new File(audioFilePath);
        if (!input.isFile() || !cache.equals(input.getParentFile())) {
            fail("Audio file not found");
            return;
        }
        audio = input;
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
                cleanup();
                setState(PlaybackState.COMPLETED);
                if (listener != null) listener.onPlaybackCompleted();
            });
            next.setOnErrorListener((mp, what, extra) -> {
                if (player == mp) fail("Audio playback failed");
                return true;
            });
            next.setOnPreparedListener(mp -> {
                if (player != mp) return;
                try {
                    focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                            .setAudioAttributes(attributes)
                            .setOnAudioFocusChangeListener(change -> {
                                if (player == mp && change < 0) fail("Audio playback interrupted");
                            }).build();
                    if (audioManager.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                        mp.start();
                    } else {
                        fail("Audio focus denied");
                    }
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
    }

    private void cleanup() {
        MediaPlayer old = player;
        player = null;
        if (old != null) old.release();
        if (focus != null) {
            audioManager.abandonAudioFocusRequest(focus);
            focus = null;
        }
        if (audio != null) {
            audio.delete();
            audio = null;
        }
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
