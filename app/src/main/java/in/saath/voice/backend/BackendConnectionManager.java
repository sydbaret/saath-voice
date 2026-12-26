package in.saath.voice.backend;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
public class BackendConnectionManager {
    private static final String TAG = "BackendConnectionManager";
    private static final String PREFS = "saath_backend_prefs";
    private static final String KEY_PAIRING_CREDENTIAL = "pairing_credential";
    private static final String KEY_PROVIDER = "voice_provider";
    private static final String KEY_BACKEND_CONNECTED = "backend_connected";
    private static final String KEY_BACKEND_AVAILABLE = "backend_available";
    private static final long HEALTH_CHECK_INTERVAL_MS = 30000;
    private static BackendConnectionManager instance;
    private final Context context;
    private final SharedPreferences prefs;
    private final ExecutorService executor;
    private final Handler handler;
    private final BackendClient client;
    private volatile boolean connected = false;
    private volatile boolean available = false;
    private volatile String pairingCredential;
    private CompletableFuture<Void> healthFuture;
    private Runnable healthRunnable;
    private boolean running = false;
    private BackendConnectionManager(Context context) {
        this.context = context.getApplicationContext();
        this.client = new BackendClient(context);
        this.prefs = this.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        this.executor = Executors.newSingleThreadExecutor();
        this.handler = new Handler(Looper.getMainLooper());
    }
    public static synchronized BackendConnectionManager getInstance(Context context) {
        if (instance == null) {
            instance = new BackendConnectionManager(context);
        }
        return instance;
    }
    public void start() {
        if (running) return;
        running = true;
        scheduleHealthCheck();
        loadCredentials();
        if (pairingCredential != null) {
            connected = true;
            available = true;
        }
    }
    public void stop() {
        running = false;
        if (healthFuture != null) {
            healthFuture.cancel(true);
            healthFuture = null;
        }
        if (healthRunnable != null) {
            handler.removeCallbacks(healthRunnable);
        }
        executor.shutdownNow();
    }
    private void scheduleHealthCheck() {
        healthRunnable = new Runnable() {
            @Override public void run() {
                if (!running) return;
                client.healthCheck().thenAccept(body -> {
                    boolean ok = false;
                    try {
                        ok = Boolean.parseBoolean(body);
                    } catch (Exception e) {
                        Log.w(TAG, "Health check parse failed", e);
                    }
                    available = ok;
                    if (ok) connected = true;
                    else connected = false;
                }).exceptionally(ex -> {
                    Log.w(TAG, "Health check failed", ex);
                    available = false;
                    connected = false;
                    return null;
                });
                handler.postDelayed(this, HEALTH_CHECK_INTERVAL_MS);
            }
        };
        handler.post(healthRunnable);
    }
    private void loadCredentials() {
        pairingCredential = prefs.getString(KEY_PAIRING_CREDENTIAL, null);
    }
    public void savePairingCredential(@NonNull String credential) {
        prefs.edit().putString(KEY_PAIRING_CREDENTIAL, credential).apply();
        this.pairingCredential = credential;
    }
    public void clearPairingCredential() {
        prefs.edit().remove(KEY_PAIRING_CREDENTIAL).apply();
        this.pairingCredential = null;
    }
    public void setProvider(@NonNull String provider) {
        prefs.edit().putString(KEY_PROVIDER, provider).apply();
    }
    public @NonNull String getProvider() {
        return prefs.getString(KEY_PROVIDER, "android_speech");
    }
    public boolean isConnected() {
        return connected;
    }
    public boolean isAvailable() {
        return available;
    }
    public @Nullable String getPairingCredential() {
        return pairingCredential;
    }
    public void requestPairing(@NonNull String credential, @NonNull java.util.function.Consumer<Boolean> callback) {
        executor.execute(() -> {
            try {
                client.healthCheck().thenApply(body -> {
                    savePairingCredential(credential);
                    callback.accept(true);
                    return body;
                }).get(5, TimeUnit.SECONDS);
            } catch (Exception e) {
                Log.e(TAG, "Pairing failed", e);
                callback.accept(false);
            }
        });
    }
    public void disconnect() {
        connected = false;
        available = false;
        prefs.edit().remove(KEY_PAIRING_CREDENTIAL).apply();
        clearPairingCredential();
    }
    public void unpair() {
        clearPairingCredential();
        disconnect();
    }
}
