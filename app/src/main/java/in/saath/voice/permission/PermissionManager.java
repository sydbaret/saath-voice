package in.saath.voice.permission;
import android.content.Context;
import android.content.pm.PackageManager;
import androidx.core.content.ContextCompat;
public class PermissionManager {
    public static boolean hasRecordAudio(Context context) {
        return ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED;
    }
    public static boolean hasAccessibility(Context context) {
        return ContextCompat.checkSelfPermission(context, android.Manifest.permission.BIND_ACCESSIBILITY_SERVICE)
            == PackageManager.PERMISSION_GRANTED;
    }
}
