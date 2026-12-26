package in.saath.voice;
import android.app.Application;
import in.saath.voice.backend.BackendConnectionManager;
public class SaathApplication extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        BackendConnectionManager.getInstance(this).start();
    }
}
