package in.saath.voice.diagnostics;

import android.util.Log;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/** Aggregate bridge diagnostics. Never retain utterances, prompts, URLs, credentials or errors. */
public final class DevelopmentDiagnostics {
    private DevelopmentDiagnostics() {}

    private static final String TAG = "DevelopmentDiagnostics";
    private static final AtomicInteger successes = new AtomicInteger();
    private static final AtomicInteger failures = new AtomicInteger();
    private static final AtomicInteger recognitions = new AtomicInteger();
    private static final AtomicInteger syntheses = new AtomicInteger();

    public enum Provider { SAARAS, BULBUL }

    public static void record(Provider provider, String model, String language, int status,
                              long durationMs, boolean success) {
        if (provider == Provider.SAARAS) recognitions.incrementAndGet();
        else syntheses.incrementAndGet();
        if (success) successes.incrementAndGet();
        else failures.incrementAndGet();

        String modelLabel = ("saaras:v4".equals(model) || "bulbul:v3".equals(model)) ? model : "other";
        String languageLabel = ("hi-IN".equals(language) || "bn-IN".equals(language)) ? language : "other";
        try {
            if (Log.isLoggable(TAG, Log.DEBUG)) {
                Log.d(TAG, String.format(Locale.ROOT,
                        "provider=%s model=%s lang=%s status=%d duration=%dms success=%b successes=%d failures=%d",
                        provider, modelLabel, languageLabel, status, durationMs, success,
                        successes.get(), failures.get()));
            }
        } catch (RuntimeException unavailable) {
            // Diagnostics must not turn a completed speech request into a failure.
        }
    }

    public static int getRequestCount() { return successes.get() + failures.get(); }
    public static int getSuccessCount() { return successes.get(); }
    public static int getErrorCount() { return failures.get(); }
    public static int getRecognitionCount() { return recognitions.get(); }
    public static int getSynthesisCount() { return syntheses.get(); }
}
