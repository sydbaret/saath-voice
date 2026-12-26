package in.saath.voice.ui;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;
import in.saath.voice.R;
import java.io.File;
import androidx.appcompat.app.AppCompatActivity;
import in.saath.voice.command.CommandParser;
import in.saath.voice.contact.ContactRepository;
import in.saath.voice.language.LanguageManager;
import in.saath.voice.permission.PermissionManager;
import in.saath.voice.speech.SpeechResultListener;
import in.saath.voice.speech.SpeechRecognizer;
import in.saath.voice.speech.SpeechProviderManager;
import in.saath.voice.backend.BackendClient;
import in.saath.voice.speech.SpeechSynthesisProvider;
import in.saath.voice.ui.panel.VoiceInteractionPanel;
import in.saath.voice.interaction.VoiceInteractionManager;
import in.saath.voice.accessibility.DummyNavigator;
import in.saath.voice.backend.BackendConnectionManager;
public class MainActivity extends AppCompatActivity {
    public static final String EXTRA_START_VOICE = "in.saath.voice.EXTRA_START_VOICE";
    private LanguageManager languageManager;
    private ContactRepository contactRepository;
    private SpeechRecognizer speechRecognizer;
    private CommandParser commandParser;
    private Button btnLanguage, btnSetup, btnFind, btnStop, btnManageContacts, btnSettings;
    private ImageButton btnMic;
    private TextView tvBackendStatus;
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        languageManager = new LanguageManager(this);
        contactRepository = new ContactRepository(this);
        speechRecognizer = SpeechProviderManager.selectRecognitionProvider(this, languageManager);
        commandParser = new CommandParser(contactRepository, speechRecognizer);
        BackendConnectionManager.getInstance(this).start();
        initViews();
        setupListeners();
        if (getIntent() != null && getIntent().getBooleanExtra(EXTRA_START_VOICE, false)) {
            startVoiceFromWidget();
        }
    }
    private void initViews() {
        btnLanguage = findViewById(R.id.btn_language);
        btnSetup = findViewById(R.id.btn_setup_contact);
        btnFind = findViewById(R.id.btn_find_contact);
        btnStop = findViewById(R.id.btn_stop);
        btnManageContacts = findViewById(R.id.btn_manage_contacts);
        btnSettings = findViewById(R.id.btn_settings);
        btnMic = findViewById(R.id.btn_microphone);
        tvBackendStatus = findViewById(R.id.tv_backend_status);
    }
    private void setupListeners() {
        btnLanguage.setOnClickListener(v -> {
            Intent i = new Intent(this, LanguageSelectActivity.class);
            startActivity(i);
        });
        btnSetup.setOnClickListener(v -> {
            Intent i = new Intent(this, ContactSetupActivity.class);
            startActivity(i);
        });
        btnManageContacts.setOnClickListener(v -> {
            Intent i = new Intent(this, ContactListActivity.class);
            startActivity(i);
        });
        btnFind.setOnClickListener(v -> {
            contactRepository.load();
        });
        btnStop.setOnClickListener(v -> finish());
        btnSettings.setOnClickListener(v -> {
            Intent i = new Intent(this, SettingsActivity.class);
            startActivity(i);
        });
        btnMic.setOnClickListener(v -> {
            if (!PermissionManager.hasRecordAudio(this)) {
                return;
            }
            VoiceInteractionPanel panel = new VoiceInteractionPanel();
            panel.show(getSupportFragmentManager(), "RecordingPanel");
            in.saath.voice.speech.AudioRecorder recorder = new in.saath.voice.speech.AudioRecorder(this, new in.saath.voice.speech.AudioRecorder.Callback() {
                @Override public void onStatus(String status) {
                    panel.setStatus(status);
                }
                @Override public void onRecordingComplete(File file) {
                    panel.dismiss();
                    if (file != null && file.exists()) {
                        file.delete();
                    }
                    Toast.makeText(MainActivity.this, MainActivity.this.getString(R.string.str_recording_saved), Toast.LENGTH_SHORT).show();
                }
                @Override public void onError(String error) {
                    panel.dismiss();
                    Toast.makeText(MainActivity.this, error, Toast.LENGTH_SHORT).show();
                }
            });
            recorder.start();
            panel.setOnStopClickListener(() -> {
                recorder.cancel();
                panel.dismiss();
            });
        });
    }
    private void startVoiceFromWidget() {
        if (!PermissionManager.hasRecordAudio(this)) {
            return;
        }
        VoiceInteractionManager.resetInstance();
        BackendClient backendClient = new BackendClient(this);
        SpeechSynthesisProvider synthesisProvider = SpeechProviderManager.selectSynthesisProvider(this, backendClient);
        VoiceInteractionManager manager = VoiceInteractionManager.getInstance(
                this,
                speechRecognizer,
                commandParser,
                contactRepository,
                new DummyNavigator(this),
                synthesisProvider);
        VoiceInteractionPanel panel = new VoiceInteractionPanel();
        panel.attachManager(manager);
        panel.show(getSupportFragmentManager(), "VoiceInteractionPanel");
        manager.start();
    }
}
