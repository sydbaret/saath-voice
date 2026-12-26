package in.saath.voice.audio;

import android.content.Context;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import in.saath.voice.ui.panel.VoiceInteractionPanel;
import java.io.File;
import java.io.IOException;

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

    private final Context context;
    private final AudioManager audioManager;
    private MediaPlayer mediaPlayer;
    private PlaybackState currentState = PlaybackState.IDLE;
    private PlaybackStateListener listener;
    private File currentAudioFile;
    private boolean isAudioFocusRequest = false;

    public AudioPlaybackManager(@NonNull Context context) {
        this.context = context.getApplicationContext();
        this.audioManager = (AudioManager) this.context.getSystemService(Context.AUDIO_SERVICE);
        this.mediaPlayer = new MediaPlayer();
        this.mediaPlayer.setOnCompletionListener(mp -> {
            releaseMediaPlayer();
            if (currentAudioFile != null && currentAudioFile.exists()) {
                currentAudioFile.delete();
            }
            if (listener != null) {
                listener.onPlaybackCompleted();
            }
        });
        this.mediaPlayer.setOnErrorListener((mp, what, extra) -> {
            String msg = "Audio playback error: " + what + "/" + extra;
            if (listener != null) {
                listener.onPlaybackError(msg);
            }
            releaseMediaPlayer();
            return true;
        });
        this.mediaPlayer.setOnPreparedListener(mp -> {
            // Do not auto-start; caller decides when to play
        });
    }

    public void setListener(@Nullable PlaybackStateListener listener) {
        this.listener = listener;
        if (listener != null && currentState != PlaybackState.IDLE) {
            listener.onStateChanged(currentState);
        }
    }

    public PlaybackState getCurrentState() {
        return currentState;
    }

    public synchronized void play(@NonNull String audioFilePath) {
        if (currentState == PlaybackState.SPEAKING) {
            stop();
        }
        if (listener != null) {
            listener.onStateChanged(PlaybackState.SPEAKING);
        }
        currentState = PlaybackState.SPEAKING;
        File file = new File(audioFilePath);
        if (!file.exists()) {
            if (listener != null) {
                listener.onPlaybackError("Audio file not found: " + audioFilePath);
            }
            return;
        }
        currentAudioFile = file;
        try {
            mediaPlayer.reset();
            mediaPlayer.setDataSource(file.getAbsolutePath());
            mediaPlayer.setAudioAttributes(new android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build());
            mediaPlayer.prepareAsync();
            mediaPlayer.setOnPreparedListener(mp -> {
                try {
                    int focusResult = audioManager.requestAudioFocus(
                            afChangeListener,
                            AudioManager.STREAM_MUSIC,
                            AudioManager.AUDIOFOCUS_GAIN
                    );
                    if (focusResult == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                        isAudioFocusRequest = true;
                        mediaPlayer.start();
                    } else {
                        if (listener != null) {
                            listener.onPlaybackError("Audio focus denied");
                        }
                        releaseMediaPlayer();
                    }
                } catch (IllegalStateException e) {
                    if (listener != null) {
                        listener.onPlaybackError("MediaPlayer illegal state: " + e.getMessage());
                    }
                    releaseMediaPlayer();
                }
            });
        } catch (IOException e) {
            if (listener != null) {
                listener.onPlaybackError("Failed to set data source: " + e.getMessage());
            }
            releaseMediaPlayer();
        }
    }

    public synchronized void stop() {
        if (currentState == PlaybackState.SPEAKING || currentState == PlaybackState.WAITING_FOR_RESPONSE) {
            if (mediaPlayer != null) {
                mediaPlayer.stop();
                mediaPlayer.release();
                mediaPlayer = new MediaPlayer();
            }
            releaseAudioFocus();
            if (currentAudioFile != null && currentAudioFile.exists()) {
                currentAudioFile.delete();
            }
            currentAudioFile = null;
            if (listener != null) {
                listener.onStateChanged(PlaybackState.CANCELLED);
            }
            currentState = PlaybackState.CANCELLED;
        }
    }

    public synchronized void release() {
        stop();
        if (listener != null) {
            listener.onStateChanged(PlaybackState.IDLE);
        }
    }

    private AudioManager.OnAudioFocusChangeListener afChangeListener = focusChange -> {
        if (focusChange == AudioManager.AUDIOFOCUS_LOSS || focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                mediaPlayer.stop();
                mediaPlayer.release();
                mediaPlayer = new MediaPlayer();
            }
            releaseAudioFocus();
            if (listener != null) {
                listener.onStateChanged(PlaybackState.ERROR);
            }
        } else if (focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                mediaPlayer.setVolume(0.1f, 0.1f);
            }
        } else if (focusChange == AudioManager.AUDIOFOCUS_GAIN) {
            if (mediaPlayer != null && !mediaPlayer.isPlaying()) {
                try {
                    mediaPlayer.start();
                } catch (IllegalStateException e) {
                    if (listener != null) {
                        listener.onPlaybackError("Failed to resume: " + e.getMessage());
                    }
                }
            }
        }
    };

    private void releaseAudioFocus() {
        if (isAudioFocusRequest) {
            audioManager.abandonAudioFocus(afChangeListener);
            isAudioFocusRequest = false;
        }
    }

    private void releaseMediaPlayer() {
        if (mediaPlayer != null) {
            try {
                if (mediaPlayer.isPlaying()) {
                    mediaPlayer.stop();
                }
                mediaPlayer.release();
            } catch (IllegalStateException e) {
                // ignore
            }
            mediaPlayer = new MediaPlayer();
        }
    }
}
