package in.saath.voice.backend;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import in.saath.voice.config.SpeechConfiguration;
import in.saath.voice.diagnostics.DevelopmentDiagnostics;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.Arrays;

public class BackendClient {
    private static final String TAG = "BackendClient";
    private final Context context;
    private final ConnectivityManager connectivityManager;
    private final Map<String, CompletableFuture<String>> inFlight = new ConcurrentHashMap<>();

    public BackendClient(Context context) {
        this.context = context.getApplicationContext();
        this.connectivityManager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
    }

    private SpeechConfiguration getConfig() {
        return SpeechConfiguration.getInstance(context);
    }

    public boolean isNetworkAvailable() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Network active = connectivityManager.getActiveNetwork();
            if (active != null) {
                NetworkCapabilities caps = connectivityManager.getNetworkCapabilities(active);
                return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
            }
        }
        return false;
    }

    public CompletableFuture<String> healthCheck() {
        return sendRequestInternal("GET", "/health", null, null);
    }

    public CompletableFuture<String> getPairingCredential() {
        return sendRequestInternal("GET", "/pairing-credential", null, null);
    }

    public CompletableFuture<String> speechToText(String audioBase64) {
        String body = "{\"audio\":\"" + audioBase64 + "\"}";
        return sendRequestInternal("POST", "/speech-to-text", body.getBytes(StandardCharsets.UTF_8), "application/json");
    }

    public CompletableFuture<String> speechToTextMultipart(File audioFile, String languageCode, String model, String mode) {
        try {
            byte[] body = buildMultipartBody(audioFile, languageCode, model, mode);
            DevelopmentDiagnostics.logRequestStart("saaras", model, languageCode, "/speech-to-text");
            CompletableFuture<String> future = sendRequestMultipart("POST", "/speech-to-text", body, "multipart/form-data");
            future.whenComplete((result, error) -> {
                try {
                    if (audioFile != null && audioFile.exists()) {
                        audioFile.delete();
                    }
                } catch (Exception e) {
                    // ignore cleanup errors
                }
                DevelopmentDiagnostics.logRequestEnd("saaras", model, languageCode, "/speech-to-text",
                        error == null ? 200 : 500,
                        error == null ? 0L : 0L,
                        error == null);
            });
            return future;
        } catch (IOException e) {
            CompletableFuture<String> cf = new CompletableFuture<>();
            cf.completeExceptionally(e);
            DevelopmentDiagnostics.logRequestEnd("saaras", model, "", "/speech-to-text", 0, 0, false);
            return cf;
        }
    }

    public CompletableFuture<String> textToSpeech(String text) {
        String body = "{\"text\":\"" + text + "\"}";
        return sendRequestInternal("POST", "/text-to-speech", body.getBytes(StandardCharsets.UTF_8), "application/json");
    }

    public CompletableFuture<byte[]> textToSpeechBulbul(String text, String languageCode, String speaker, double pace, String outputFormat, int timeoutMs) {
        if (!isNetworkAvailable()) {
            CompletableFuture<byte[]> cf = new CompletableFuture<>();
            cf.completeExceptionally(new IOException("No network connectivity"));
            return cf;
        }
        String body = String.format(
            "{\"text\":\"%s\",\"model\":\"%s\",\"language_code\":\"%s\",\"speaker\":\"%s\",\"pace\":%s,\"output_format\":\"%s\"}",
            escapeJson(text), getConfig().getBulbulModel(), languageCode, speaker, pace, outputFormat
        );
        return sendRequestInternal("POST", "/text-to-speech", body.getBytes(StandardCharsets.UTF_8), "application/json").thenApply(response -> {
            try {
                Gson gson = new Gson();
                JsonObject json = gson.fromJson(response, JsonObject.class);
                String audios = json.get("audios").getAsString();
                return java.util.Base64.getDecoder().decode(audios);
            } catch (Exception e) {
                throw new RuntimeException("Invalid Bulbul response: " + e.getMessage(), e);
            }
        });
    }

    private String escapeJson(String text) {
        return text.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private byte[] buildMultipartBody(File audioFile, String languageCode, String model, String mode) throws IOException {
        String boundary = UUID.randomUUID().toString();
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        String lineEnd = "\r\n";
        byte[] lineEndBytes = lineEnd.getBytes();
        bos.write("--".getBytes());
        bos.write(boundary.getBytes());
        bos.write(lineEndBytes);
        bos.write(("Content-Disposition: form-data; name=\"language_code\"\r\n").getBytes());
        bos.write(("Content-Type: text/plain\r\n\r\n").getBytes());
        bos.write((languageCode + "\r\n").getBytes());

        bos.write(lineEndBytes);
        bos.write(("Content-Disposition: form-data; name=\"model\"\r\n").getBytes());
        bos.write(("Content-Type: text/plain\r\n\r\n").getBytes());
        bos.write((model + "\r\n").getBytes());

        bos.write(lineEndBytes);
        bos.write(("Content-Disposition: form-data; name=\"mode\"\r\n").getBytes());
        bos.write(("Content-Type: text/plain\r\n\r\n").getBytes());
        bos.write((mode + "\r\n").getBytes());

        bos.write(lineEndBytes);
        bos.write(("Content-Disposition: form-data; name=\"file\"; filename=\"" + audioFile.getName() + "\"\r\n").getBytes());
        bos.write(("Content-Type: " + getConfig().getAudioMimeType() + "\r\n\r\n").getBytes());

        FileInputStream fis = new FileInputStream(audioFile);
        byte[] buffer = new byte[getConfig().getMultipartBufferSize()];
        int len;
        while ((len = fis.read(buffer)) != -1) {
            bos.write(buffer, 0, len);
        }
        fis.close();

        bos.write(lineEndBytes);
        bos.write("--".getBytes());
        bos.write(boundary.getBytes());
        bos.write("--".getBytes());
        bos.write(lineEndBytes);

        bos.flush();
        return bos.toByteArray();
    }

    private CompletableFuture<String> sendRequestMultipart(String method, String path, byte[] body, String contentType) {
        return sendRequestInternal(method, path, body, contentType);
    }

    private CompletableFuture<String> sendRequestInternal(String method, String path, byte[] body, String contentType) {
        String key = method + ":" + path + ":" + Arrays.hashCode(body);
        if (inFlight.containsKey(key)) {
            return inFlight.get(key);
        }
        CompletableFuture<String> cf = new CompletableFuture<>();
        inFlight.put(key, cf);
        try {
            if (!isNetworkAvailable()) {
                cf.completeExceptionally(new IOException("No network connectivity"));
                return cf;
            }
            String fullUrl = getConfig().getBaseUrl() + path;
            HttpURLConnection conn = null;
            int retryCount = 0;
            while (true) {
                try {
                    URL url = new URL(fullUrl);
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setRequestMethod(method);
                    conn.setConnectTimeout(getConfig().getTimeoutMs());
                    conn.setReadTimeout(getConfig().getTimeoutMs());
                    conn.setRequestProperty("X-Pairing-Credential", BackendConnectionManager.getInstance(context).getPairingCredential());
                    conn.setRequestProperty("Content-Type", contentType);
                    if ("POST".equalsIgnoreCase(method) && body != null) {
                        conn.setDoOutput(true);
                        try (OutputStream os = conn.getOutputStream()) {
                            os.write(body);
                        }
                    }
                    int code = conn.getResponseCode();
                    BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        sb.append(line);
                    }
                    reader.close();
                    conn.disconnect();
                    if (code >= 400) {
                        String resp = sb.toString();
                        if (retryCount < getConfig().getMaxRetries() && (code == 429 || code >= 500)) {
                            long backoff = getConfig().getInitialBackoffMs() * (1L << retryCount);
                            try {
                                TimeUnit.MILLISECONDS.sleep(backoff);
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                                break;
                            }
                            retryCount++;
                            continue;
                        }
                        cf.complete(resp);
                        return cf;
                    }
                    cf.complete(sb.toString());
                    return cf;
                } catch (Exception e) {
                    if (retryCount < getConfig().getMaxRetries()) {
                        long backoff = getConfig().getInitialBackoffMs() * (1L << retryCount);
                        try {
                            TimeUnit.MILLISECONDS.sleep(backoff);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                        retryCount++;
                        continue;
                    }
                    cf.completeExceptionally(e);
                    return cf;
                } finally {
                    if (conn != null) {
                        conn.disconnect();
                    }
                }
            }
        } catch (Exception e) {
            cf.completeExceptionally(e);
        } finally {
            inFlight.remove(key);
        }
        return cf;
    }
}
