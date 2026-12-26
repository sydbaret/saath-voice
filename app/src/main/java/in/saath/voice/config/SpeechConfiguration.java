package in.saath.voice.config;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioFormat;
import org.json.JSONObject;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public class SpeechConfiguration {
    private static volatile SpeechConfiguration instance;
    private final Context context;
    private final SharedPreferences prefs;

    private SpeechConfiguration(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = context.getSharedPreferences("speech_config", Context.MODE_PRIVATE);
    }

    public static SpeechConfiguration getInstance(Context context) {
        if (instance == null) {
            synchronized (SpeechConfiguration.class) {
                if (instance == null) {
                    instance = new SpeechConfiguration(context);
                }
            }
        }
        return instance;
    }

    public String getBaseUrl() { return prefs.getString("base_url", "https://api.saath.in/v1"); }
    public int getTimeoutMs() { return prefs.getInt("timeout_ms", 30000); }
    public int getMaxRetries() { return prefs.getInt("max_retries", 3); }
    public int getInitialBackoffMs() { return prefs.getInt("initial_backoff_ms", 1000); }
    public int getSampleRate() { return prefs.getInt("sample_rate", 16000); }
    public int getChannelConfig() { return prefs.getInt("channel_config", 1); }
    public int getAudioFormat() { return AudioFormat.ENCODING_PCM_16BIT; }
    public int getBufferDurationMs() { return prefs.getInt("buffer_duration_ms", 1000); }
    public int getSilenceThreshold() { return prefs.getInt("silence_threshold", 500); }
    public int getInitialSilenceMs() { return prefs.getInt("initial_silence_ms", 800); }
    public int getPauseTimeoutMs() { return prefs.getInt("pause_timeout_ms", 2000); }
    public int getMaxPauseMs() { return prefs.getInt("max_pause_ms", 5000); }
    public int getMaxDurationMs() { return prefs.getInt("max_duration_ms", 30000); }
    public String getRecordPrefix() { return prefs.getString("record_prefix", ""); }
    public String getRecordSuffix() { return prefs.getString("record_suffix", ""); }
    public String getRecordFilePrefix() { return prefs.getString("record_prefix", ""); }
    public String getRecordFileSuffix() { return prefs.getString("record_suffix", ""); }
    public String getBulbulTempPrefix() { return prefs.getString("bulbul_temp_prefix", "saath_bulbul_"); }
    public String getSaarasModel() { return prefs.getString("saaras_model", "saaras-v2"); }
    public String getSaarasMode() { return prefs.getString("saaras_mode", "16khz_8bit"); }
    public String getBulbulModel() { return prefs.getString("bulbul_model", "bulbul-v2"); }
    public String getDefaultLanguage() { return prefs.getString("default_language", "hi-IN"); }
    public String getLanguageCode() { return prefs.getString("language_code", "hi-IN"); }
    public void setLanguageCode(String code) {
        prefs.edit().putString("language_code", code + "-IN").apply();
    }
    public String getRecognitionProvider() { return prefs.getString("recognition_provider", "saaras"); }
    public void setRecognitionProvider(String provider) {
        prefs.edit().putString("recognition_provider", provider).apply();
    }
    public String getDefaultPlatform() { return prefs.getString("default_platform", "whatsapp"); }
    public Set<String> getStopWords() {
        Set<String> s = prefs.getStringSet("stop_words", new HashSet<>());
        return s == null ? new HashSet<>() : s;
    }
    public int getWhatsAppTimeoutMs() { return prefs.getInt("whatsapp_timeout_ms", 30000); }
    public int getMaxConfirmationRetries() { return prefs.getInt("max_confirmation_retries", 2); }
    public int getConfirmationTimeoutMs() { return prefs.getInt("confirmation_timeout_ms", 10000); }
    public String getWhatsAppPackageName() { return prefs.getString("whatsapp_package", "com.whatsapp"); }
    public String getAudioMimeType() { return prefs.getString("audio_mime_type", "audio/pcm"); }
    public int getMultipartBufferSize() { return prefs.getInt("multipart_buffer_size", 8192); }
    public Set<String> getVoiceCallKeywords() { return parseKeywords("voice_call_keywords"); }
    public Set<String> getVideoCallKeywords() { return parseKeywords("video_call_keywords"); }
    public Set<String> getOpenChatKeywords() { return parseKeywords("open_chat_keywords"); }
    public Set<String> getFindKeywords() { return parseKeywords("find_keywords"); }
    public Set<String> getCancelKeywords() { return parseKeywords("cancel_keywords"); }
    public Set<String> getCallKeywords() { return parseKeywords("call_keywords"); }
    public Set<String> getNegationKeywords() { return parseKeywords("negation_keywords"); }
    public Set<String> getRelationshipKeywords() { return parseKeywords("relationship_keywords"); }

    public String getClarificationTemplate(String field, String language) {
        String raw = prefs.getString("clarification_templates", "");
        try {
            JSONObject root = new JSONObject(raw);
            String lang = language != null ? language : getDefaultLanguage();
            JSONObject langObj = root.optJSONObject(lang);
            if (langObj != null) {
                JSONObject fieldObj = langObj.optJSONObject(field != null ? field : "");
                if (fieldObj != null) {
                    return fieldObj.optString(field != null ? field : "", "");
                }
            }
        } catch (Exception e) {
        }
        return (language != null ? language : getDefaultLanguage()) + ": please provide " + (field != null ? field : "");
    }

    private Set<String> parseKeywords(String key) {
        String raw = prefs.getString(key, "");
        if (raw == null || raw.isEmpty()) return Collections.emptySet();
        String[] parts = raw.split(",\\s*");
        Set<String> set = new HashSet<>();
        for (String p : parts) set.add(p);
        return set;
    }
}
