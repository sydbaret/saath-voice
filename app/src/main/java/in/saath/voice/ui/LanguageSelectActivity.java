package in.saath.voice.ui;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import androidx.appcompat.app.AppCompatActivity;
import in.saath.voice.R;
import in.saath.voice.language.Language;
import in.saath.voice.language.LanguageManager;
public class LanguageSelectActivity extends AppCompatActivity {
    private LanguageManager languageManager;
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_language_select);
        languageManager = new LanguageManager(this);
        initViews();
    }
    private void initViews() {
        findViewById(R.id.btn_hindi).setOnClickListener(v -> {
            languageManager.setLanguage(Language.HINDI);
            finish();
        });
        findViewById(R.id.btn_bengali).setOnClickListener(v -> {
            languageManager.setLanguage(Language.BENGALI);
            finish();
        });
    }
}
