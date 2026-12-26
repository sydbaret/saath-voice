package in.saath.voice.widget;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import in.saath.voice.R;
import in.saath.voice.ui.MainActivity;
import in.saath.voice.permission.PermissionManager;
public class VoiceWidgetActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!PermissionManager.hasRecordAudio(this)) {
            Toast.makeText(this, R.string.widget_permission_missing, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        Intent intent = getIntent();
        boolean startVoice = intent != null && intent.getBooleanExtra(MainActivity.EXTRA_START_VOICE, false);
        Intent mainIntent = new Intent(this, MainActivity.class);
        if (startVoice) {
            mainIntent.putExtra(MainActivity.EXTRA_START_VOICE, true);
        }
        mainIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(mainIntent);
        finish();
    }
}
