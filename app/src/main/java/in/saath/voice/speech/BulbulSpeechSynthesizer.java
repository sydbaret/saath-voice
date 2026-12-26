package in.saath.voice.speech;
import android.content.Context;
import android.media.MediaPlayer;
import in.saath.voice.R;
import androidx.annotation.NonNull;
import in.saath.voice.future.BulbulService;
import in.saath.voice.config.SpeechConfiguration;
import in.saath.voice.diagnostics.DevelopmentDiagnostics;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
public class BulbulSpeechSynthesizer implements SpeechSynthesisProvider {
    private static final String TAG = "BulbulSpeechSynthesizer";
    private final Context context;
    private final in.saath.voice.future.BulbulService bulbulService;
    private MediaPlayer mediaPlayer;
    public BulbulSpeechSynthesizer(Context context, in.saath.voice.future.BulbulService bulbulService) {
        this.context = context.getApplicationContext();
        this.bulbulService = bulbulService;
    }
    private SpeechConfiguration getConfig() {
        return SpeechConfiguration.getInstance(context);
    }
    @Override
    public String getProviderName() {
        return "bulbul";
    }
    @Override
    public boolean isAvailable() {
        return true;
    }
    @Override
    public void synthesize(@NonNull String text, SpeechResultListener listener) {
        if (mediaPlayer != null) {
            mediaPlayer.stop();
            mediaPlayer.release();
            mediaPlayer = null;
        }
        long start = System.currentTimeMillis();
        new Thread(() -> {
            try {
                byte[] audio = bulbulService.synthesize(text);
                if (audio == null || audio.length == 0) {
                    listener.onError("Empty audio generated");
                    return;
                }
                File tempFile = writeTempFile(audio);
                long duration = System.currentTimeMillis() - start;
                DevelopmentDiagnostics.logSynthesis(getProviderName(), getConfig().getBulbulModel(), getConfig().getDefaultLanguage(), duration, true);
                listener.onResult(tempFile.getAbsolutePath());
            } catch (Exception e) {
                long duration = System.currentTimeMillis() - start;
                DevelopmentDiagnostics.logSynthesis(getProviderName(), getConfig().getBulbulModel(), getConfig().getDefaultLanguage(), duration, false);
                listener.onError("Synthesis failed: " + e.getMessage());
            }
        }).start();
    }
    @Override
    public void stop() {
        if (mediaPlayer != null) {
            mediaPlayer.stop();
            mediaPlayer.release();
            mediaPlayer = null;
        }
    }
    private File writeTempFile(byte[] audio) throws IOException {
        File cacheDir = context.getCacheDir();
        File tempFile = new File(cacheDir, getConfig().getBulbulTempPrefix() + System.currentTimeMillis() + getConfig().getRecordFileSuffix());
        try (FileOutputStream fos = new FileOutputStream(tempFile)) {
            fos.write(audio);
        }
        return tempFile;
    }
    private void cleanupMediaPlayer() {
        if (mediaPlayer != null) {
            mediaPlayer.stop();
            mediaPlayer.release();
            mediaPlayer = null;
        }
    }
}
