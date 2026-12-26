package in.saath.voice.ui;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import androidx.appcompat.app.AppCompatActivity;
import in.saath.voice.R;
import in.saath.voice.contact.Contact;
import in.saath.voice.contact.ContactRepository;
public class ContactSetupActivity extends AppCompatActivity {
    private ContactRepository contactRepository;
    private EditText etExact, etSpoken, etHindi, etBengali;
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_contact_setup);
        contactRepository = new ContactRepository(this);
        initViews();
    }
    private void initViews() {
        etExact = findViewById(R.id.et_exact_name);
        etSpoken = findViewById(R.id.et_spoken_name);
        etHindi = findViewById(R.id.et_hindi);
        etBengali = findViewById(R.id.et_bengali);
        findViewById(R.id.btn_save).setOnClickListener(v -> {
            Contact contact = new Contact();
            contact.setExactName(etExact.getText().toString());
            contact.setSpokenName(etSpoken.getText().toString());
            contact.setHindiPronunciation(etHindi.getText().toString());
            contact.setBengaliPronunciation(etBengali.getText().toString());
            contactRepository.save(contact);
            finish();
        });
    }
}
