package in.saath.voice.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import in.saath.voice.R;
import in.saath.voice.contact.Contact;
import in.saath.voice.contact.ContactRepository;
import in.saath.voice.speech.SpeechRecognizer;
import in.saath.voice.speech.SpeechProviderManager;
import in.saath.voice.language.LanguageManager;
import in.saath.voice.speech.SpeechResultListener;
import java.util.ArrayList;
import java.util.List;

public class TeachAnotherNameActivity extends AppCompatActivity {
    public static final String EXTRA_CONTACT_ID = "extra_contact_id";
    private ContactRepository contactRepository;
    private Contact contact;
    private LinearLayout llNicknamesList;
    private TextView tvReviewResult;
    private TextView tvConfirmSpoken;
    private String pendingSpokenNickname = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_teach_another_name);
        contactRepository = new ContactRepository(this);
        String contactId = getIntent().getStringExtra(EXTRA_CONTACT_ID);
        if (contactId == null) {
            finish();
            return;
        }
        contact = contactRepository.loadById(contactId);
        if (contact == null) {
            finish();
            return;
        }
        findViewById(R.id.btn_save).setOnClickListener(v -> saveAll());
        findViewById(R.id.btn_test).setOnClickListener(v -> testRecognition());
        findViewById(R.id.btn_add_manual).setOnClickListener(v -> addManualNickname());
        findViewById(R.id.btn_speak).setOnClickListener(v -> speakNickname());
        findViewById(R.id.btn_confirm_spoken).setOnClickListener(v -> confirmSpokenNickname());
        findViewById(R.id.btn_cancel_spoken).setOnClickListener(v -> cancelSpoken());

        TextView tvContact = findViewById(R.id.tv_contact_name);
        tvContact.setText(contact.getExactName());

        llNicknamesList = findViewById(R.id.ll_nicknames_list);
        tvReviewResult = findViewById(R.id.tv_review_result);
        tvConfirmSpoken = findViewById(R.id.btn_confirm_spoken);

        loadNicknamesDisplay();
    }

    private void loadNicknamesDisplay() {
        llNicknamesList.removeAllViews();
        List<String> nicknames = contact.getNicknamesList();
        if (nicknames.isEmpty()) {
            TextView tvEmpty = new TextView(this);
            tvEmpty.setText("No nicknames yet.");
            tvEmpty.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            llNicknamesList.addView(tvEmpty);
        } else {
            for (String nick : nicknames) {
                View row = LayoutInflater.from(this).inflate(R.layout.row_nickname, null);
                TextView tvNick = row.findViewById(R.id.tv_nickname_text);
                TextView tvRemove = row.findViewById(R.id.btn_remove_nickname);
                tvNick.setText(nick);
                tvRemove.setOnClickListener(v -> {
                    contact.removeNickname(nick);
                    loadNicknamesDisplay();
                });
                llNicknamesList.addView(row);
            }
        }
    }

    private void addManualNickname() {
        EditText et = findViewById(R.id.et_manual_nickname);
        String input = et.getText().toString().trim();
        if (input.isEmpty()) {
            et.setError("Nickname is required.");
            return;
        }
        if (contactRepository.hasConflict(contact.getId(), input)) {
            new AlertDialog.Builder(this)
                    .setTitle("Conflict")
                    .setMessage("This nickname already exists. Please clarify with a different name.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        contact.addNickname(input);
        loadNicknamesDisplay();
        et.getText().clear();
    }

    private void speakNickname() {
        LanguageManager languageManager = new LanguageManager(this);
        SpeechRecognizer recognizer = SpeechProviderManager.selectRecognitionProvider(this, languageManager);
        tvReviewResult.setVisibility(View.VISIBLE);
        tvConfirmSpoken.setVisibility(View.VISIBLE);
        tvReviewResult.setText("Listening...");
        recognizer.startListening(new SpeechResultListener() {
            @Override public void onResult(String result) {
                tvReviewResult.setText("You said: " + result);
            }
            @Override public void onError(String error) {
                tvReviewResult.setText("Error: " + error);
            }
        });
    }

    private void confirmSpokenNickname() {
        if (pendingSpokenNickname == null) return;
        if (contactRepository.hasConflict(contact.getId(), pendingSpokenNickname)) {
            new AlertDialog.Builder(this)
                    .setTitle("Conflict")
                    .setMessage("This nickname already exists. Please clarify with a different name.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        contact.addNickname(pendingSpokenNickname);
        pendingSpokenNickname = null;
        loadNicknamesDisplay();
        tvReviewResult.setVisibility(View.GONE);
        tvConfirmSpoken.setVisibility(View.GONE);
    }

    private void cancelSpoken() {
        pendingSpokenNickname = null;
        tvReviewResult.setVisibility(View.GONE);
        tvConfirmSpoken.setVisibility(View.GONE);
    }

    private void saveAll() {
        List<String> nicknames = contact.getNicknamesList();
        String relationship = ((EditText) findViewById(R.id.et_relationship)).getText().toString().trim();
        contact.setRelationships(relationship);
        contactRepository.save(contact);
        new AlertDialog.Builder(this)
                .setTitle("Saved")
                .setMessage("Nicknames and relationship saved for " + contact.getExactName())
                .setPositiveButton("OK", (d, w) -> finish()).show();
    }

    private void testRecognition() {
        LanguageManager languageManager = new LanguageManager(this);
        SpeechRecognizer recognizer = SpeechProviderManager.selectRecognitionProvider(this, languageManager);
        recognizer.startListening(new SpeechResultListener() {
            @Override public void onResult(String result) {
                boolean found = false;
                for (String nick : contact.getNicknamesList()) {
                    if (nick.equalsIgnoreCase(result)) {
                        found = true;
                        break;
                    }
                }
                String msg = found
                        ? "Recognized: \"" + result + "\" matches a saved nickname."
                        : "Recognized: \"" + result + "\" does not match any saved nickname.";
                new AlertDialog.Builder(TeachAnotherNameActivity.this)
                        .setTitle("Test Result")
                        .setMessage(msg)
                        .setPositiveButton("OK", null).show();
            }
            @Override public void onError(String error) {
                new AlertDialog.Builder(TeachAnotherNameActivity.this)
                        .setTitle("Error")
                        .setMessage(error)
                        .setPositiveButton("OK", null).show();
            }
        });
    }
}
