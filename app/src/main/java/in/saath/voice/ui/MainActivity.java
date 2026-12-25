package in.saath.voice.ui;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import androidx.appcompat.app.AppCompatActivity;
import in.saath.voice.command.CommandParser;
import in.saath.voice.contact.ContactRepository;
import in.saath.voice.language.LanguageManager;
import in.saath.voice.permission.PermissionManager;
import in.saath.voice.speech.AndroidSpeechRecognizer;
import in.saath.voice.speech.SpeechResultListener;
import in.saath.voice.speech.SpeechRecognizer;
public class MainActivity extends AppCompatActivity {
    private LanguageManager languageManager;
    private ContactRepository contactRepository;
    private SpeechRecognizer speechRecognizer;
    private CommandParser commandParser;
    private Button btnLanguage, btnSetup, btnFind, btnStop;
    private ImageButton btnMic;
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        languageManager = new LanguageManager(this);
        contactRepository = new ContactRepository(this);
        speechRecognizer = new AndroidSpeechRecognizer(this);
        commandParser = new CommandParser(contactRepository, speechRecognizer);
        initViews();
        setupListeners();
    }
    private void initViews() {
        btnLanguage = findViewById(R.id.btn_language);
        btnSetup = findViewById(R.id.btn_setup_contact);
        btnFind = findViewById(R.id.btn_find_contact);
        btnStop = findViewById(R.id.btn_stop);
        btnMic = findViewById(R.id.btn_microphone);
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
        btnFind.setOnClickListener(v -> {
            // Touch-based find contact: load contact and trigger navigation placeholder
            contactRepository.load();
            // In full implementation, bind to AccessibilityService and navigate
        });
        btnStop.setOnClickListener(v -> finish());
        btnMic.setOnClickListener(v -> {
            if (!PermissionManager.hasRecordAudio(this)) {
                // In a real app, request permission here
                return;
            }
            speechRecognizer.startListening(new SpeechResultListener() {
                @Override public void onResult(String result) {
                    commandParser.handleVoiceInput(result, new SpeechResultListener() {
                        @Override public void onResult(String r) {
                            // handled by UI if needed
                        }
                        @Override public void onError(String e) {
                            // show error
                        }
                    });
                }
                @Override public void onError(String error) {
                    // show error
                }
            });
        });
    }
}
