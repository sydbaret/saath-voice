package in.saath.voice.ui.panel;
import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import in.saath.voice.R;
import in.saath.voice.audio.AudioPlaybackManager;
import in.saath.voice.interaction.VoiceInteractionManager;
public class VoiceInteractionPanel extends DialogFragment
        implements VoiceInteractionManager.InteractionCallback, AudioPlaybackManager.PlaybackStateListener {
    private VoiceInteractionManager manager;
    private TextView statusText;
    private Button stopButton;
    private ImageView micIndicator;
    private ImageView speakingIndicator;
    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext());
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        View view = inflater.inflate(R.layout.voice_interaction_panel, null);
        statusText = view.findViewById(R.id.panel_status);
        stopButton = view.findViewById(R.id.panel_stop);
        micIndicator = view.findViewById(R.id.panel_mic_indicator);
        speakingIndicator = view.findViewById(R.id.panel_speaking_indicator);
        builder.setView(view);
        Dialog dialog = builder.create();
        stopButton.setOnClickListener(v -> {
            if (manager != null) manager.stop();
            dismiss();
        });
        return dialog;
    }
    public void attachManager(VoiceInteractionManager manager) {
        this.manager = manager;
        if (manager != null) {
            manager.setCallback(this);
            manager.setPlaybackStateListener(this);
        }
    }
    public void setStatus(String text) {
        if (statusText != null) statusText.setText(text);
    }
    public void setOnStopClickListener(Runnable listener) {
        if (stopButton != null) {
            stopButton.setOnClickListener(v -> {
                if (listener != null) listener.run();
                if (manager != null) manager.stop();
                dismiss();
            });
        }
    }
    @Override
    public void onListening() {
        updateMic(true);
        updateSpeaking(false);
        if (statusText != null) statusText.setText(getString(R.string.voice_state_listening));
    }
    @Override
    public void onUnderstanding(String raw) {
        updateMic(true);
        updateSpeaking(false);
        if (statusText != null) statusText.setText(getString(R.string.voice_state_understanding) + ": " + raw);
    }
    @Override
    public void onIdentifyingContact(String contactName) {
        updateMic(true);
        updateSpeaking(false);
        if (statusText != null) statusText.setText(getString(R.string.voice_state_identifying_contact) + ": " + contactName);
    }
    @Override
    public void onPerformingAction() {
        updateMic(false);
        updateSpeaking(false);
        if (statusText != null) statusText.setText(getString(R.string.voice_state_performing_action));
    }
    @Override
    public void onSuccess(String result) {
        updateMic(false);
        updateSpeaking(false);
        if (statusText != null) statusText.setText(getString(R.string.voice_state_success) + " " + result);
    }
    @Override
    public void onFailure(String error) {
        updateMic(false);
        updateSpeaking(false);
        if (statusText != null) statusText.setText(getString(R.string.voice_state_failure, error));
    }
    @Override
    public void onCancelled() {
        updateMic(false);
        updateSpeaking(false);
        if (statusText != null) statusText.setText(getString(R.string.voice_state_cancelled));
    }
    @Override
    public void onStateChanged(@NonNull AudioPlaybackManager.PlaybackState state) {
        if (state == AudioPlaybackManager.PlaybackState.LISTENING || state == AudioPlaybackManager.PlaybackState.PROCESSING) {
            updateMic(true);
            updateSpeaking(false);
        } else if (state == AudioPlaybackManager.PlaybackState.SPEAKING) {
            updateMic(false);
            updateSpeaking(true);
        } else {
            updateMic(false);
            updateSpeaking(false);
        }
        if (statusText != null) {
            switch (state) {
                case IDLE:
                    statusText.setText(getString(R.string.voice_state_cancelled));
                    break;
                case LISTENING:
                    statusText.setText(getString(R.string.voice_state_listening));
                    break;
                case PROCESSING:
                    statusText.setText(getString(R.string.voice_state_understanding) + ": processing");
                    break;
                case SPEAKING:
                    statusText.setText(getString(R.string.voice_state_performing_action));
                    break;
                case WAITING_FOR_RESPONSE:
                    statusText.setText(getString(R.string.voice_state_performing_action));
                    break;
                case COMPLETED:
                    statusText.setText(getString(R.string.voice_state_success) + ": done");
                    break;
                case CANCELLED:
                    statusText.setText(getString(R.string.voice_state_cancelled));
                    break;
                case ERROR:
                    statusText.setText(getString(R.string.voice_state_failure, "Playback error"));
                    break;
                default:
                    break;
            }
        }
    }
    @Override
    public void onPlaybackCompleted() {
        // no-op; panel updates via onStateChanged if needed
    }
    @Override
    public void onPlaybackError(@NonNull String error) {
        if (statusText != null) statusText.setText(getString(R.string.voice_state_failure, error));
    }
    private void updateMic(boolean visible) {
        if (micIndicator != null) micIndicator.setVisibility(visible ? android.view.View.VISIBLE : android.view.View.GONE);
    }
    private void updateSpeaking(boolean visible) {
        if (speakingIndicator != null) speakingIndicator.setVisibility(visible ? android.view.View.VISIBLE : android.view.View.GONE);
    }
}
