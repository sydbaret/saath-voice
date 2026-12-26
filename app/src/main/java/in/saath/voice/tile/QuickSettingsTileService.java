package in.saath.voice.tile;

import android.app.PendingIntent;
import android.content.Intent;
import android.service.quicksettings.TileService;
import androidx.core.service.quicksettings.PendingIntentActivityWrapper;
import androidx.core.service.quicksettings.TileServiceCompat;
import in.saath.voice.ui.MainActivity;

public class QuickSettingsTileService extends TileService {
    @Override
    public void onClick() {
        if (isLocked()) return;
        Intent intent = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                .putExtra(MainActivity.EXTRA_START_VOICE, true);
        TileServiceCompat.startActivityAndCollapse(this,
                new PendingIntentActivityWrapper(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT, false));
    }
}
