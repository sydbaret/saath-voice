package in.saath.voice.tile;
import android.content.Context;
import android.content.Intent;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import in.saath.voice.ui.MainActivity;
public class QuickSettingsTileService extends TileService {
    @Override
    public void onClick() {
        Context ctx = getApplicationContext();
        Intent intent = new Intent(ctx, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        intent.putExtra(MainActivity.EXTRA_START_VOICE, true);
        try {
            startActivityAndCollapse(intent);
        } catch (Exception e) {
            Intent launch = new Intent(Intent.ACTION_MAIN);
            launch.addCategory(Intent.CATEGORY_HOME);
            launch.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivityAndCollapse(launch);
        }
    }
}
