package in.saath.voice.ui;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import in.saath.voice.R;
import in.saath.voice.backend.BackendConnectionManager;
import in.saath.voice.backend.BackendClient;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

public class SettingsActivity extends AppCompatActivity {
    private TextView tvStatus;
    private TextView tvProvider;
    private TextView tvExplanation;
    private Button btnDisconnect;
    private Button btnUnpair;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        tvStatus = findViewById(R.id.tv_status);
        tvProvider = findViewById(R.id.tv_provider);
        tvExplanation = findViewById(R.id.tv_explanation);
        btnDisconnect = findViewById(R.id.btn_disconnect);
        btnUnpair = findViewById(R.id.btn_unpair);

        BackendConnectionManager manager = BackendConnectionManager.getInstance(this);
        tvProvider.setText(getString(R.string.voice_provider_label) + ": " + manager.getProvider());

        tvExplanation.setText(getString(R.string.voice_explanation));

        btnDisconnect.setOnClickListener(v -> {
            manager.disconnect();
            updateStatus();
        });
        btnUnpair.setOnClickListener(v -> {
            manager.unpair();
            updateStatus();
        });
        updateStatus();
    }

    private void updateStatus() {
        BackendConnectionManager manager = BackendConnectionManager.getInstance(this);
        tvStatus.setText(getString(R.string.voice_backend_status) + ": " +
                (manager.isConnected() ? getString(R.string.voice_connected) : getString(R.string.voice_disconnected)));
    }
}
