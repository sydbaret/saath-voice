package in.saath.voice.diagnostics;

import android.util.Log;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public class DevelopmentDiagnostics {
    private static final String TAG = "DevelopmentDiagnostics";
    private static final List<String> LOG = new ArrayList<>();
    private static final AtomicInteger requestCount = new AtomicInteger(0);
    private static final AtomicInteger successCount = new AtomicInteger(0);
    private static final AtomicInteger errorCount = new AtomicInteger(0);
    private static final AtomicInteger recognitionCount = new AtomicInteger(0);
    private static final AtomicInteger synthesisCount = new AtomicInteger(0);

    public static void logRequestStart(String provider, String model, String language, String endpoint) {
        long start = System.currentTimeMillis();
        String entry = String.format("[REQ] start provider=%s model=%s lang=%s endpoint=%s ts=%d",
                provider, model, language, endpoint, start);
        LOG.add(entry);
        try { Log.d(TAG, entry); } catch (RuntimeException e) { }
    }

    public static void logRequestEnd(String provider, String model, String language, String endpoint,
                                      int statusCode, long durationMs, boolean success) {
        String entry = String.format("[REQ] end provider=%s model=%s lang=%s endpoint=%s status=%d duration=%dms success=%b",
                provider, model, language, endpoint, statusCode, durationMs, success);
        LOG.add(entry);
        try { Log.d(TAG, entry); } catch (RuntimeException e) { }
        if (success) {
            successCount.incrementAndGet();
        } else {
            errorCount.incrementAndGet();
        }
        requestCount.incrementAndGet();
    }

    public static void logRecognition(String provider, String model, String language,
                                      long durationMs, boolean success) {
        recognitionCount.incrementAndGet();
        String entry = String.format("[REC] provider=%s model=%s lang=%s duration=%dms success=%b",
                provider, model, language, durationMs, success);
        LOG.add(entry);
        try { Log.d(TAG, entry); } catch (RuntimeException e) { }
    }

    public static void logSynthesis(String provider, String model, String language,
                                    long durationMs, boolean success) {
        synthesisCount.incrementAndGet();
        String entry = String.format("[SYN] provider=%s model=%s lang=%s duration=%dms success=%b",
                provider, model, language, durationMs, success);
        LOG.add(entry);
        try { Log.d(TAG, entry); } catch (RuntimeException e) { }
    }

    public static void logStateTransition(String fromState, String toState, long timestamp) {
        String entry = String.format("[STATE] %s -> %s @%d", fromState, toState, timestamp);
        LOG.add(entry);
        try { Log.d(TAG, entry); } catch (RuntimeException e) { }
    }

    public static void logE2E(String flow, long durationMs, boolean success) {
        String entry = String.format("[E2E] flow=%s duration=%dms success=%b", flow, durationMs, success);
        LOG.add(entry);
        try { Log.d(TAG, entry); } catch (RuntimeException e) { }
    }

    public static int getRequestCount() { return requestCount.get(); }
    public static int getSuccessCount() { return successCount.get(); }
    public static int getErrorCount() { return errorCount.get(); }
    public static int getRecognitionCount() { return recognitionCount.get(); }
    public static int getSynthesisCount() { return synthesisCount.get(); }
    public static List<String> getLog() { return new ArrayList<>(LOG); }
}
