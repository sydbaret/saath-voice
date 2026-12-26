package in.saath.voice.config;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class SpeechConfiguration {
    private static final String PREFS = "speech_config";
    private static final String KEY_BASE_URL = "base_url";
    private static final String KEY_TIMEOUT_MS = "timeout_ms";
    private static final String KEY_MAX_RETRIES = "max_retries";
    private static final String KEY_INITIAL_BACKOFF_MS = "initial_backoff_ms";
    private static final String KEY_SAMPLE_RATE = "sample_rate";
    private static final String KEY_CHANNEL_CONFIG = "channel_config";
    private static final String KEY_AUDIO_FORMAT = "audio_format";
    private static final String KEY_BUFFER_DURATION_MS = "buffer_duration_ms";
    private static final String KEY_SILENCE_THRESHOLD = "silence_threshold";
    private static final String KEY_INITIAL_SILENCE_MS = "initial_silence_ms";
    private static final String KEY_PAUSE_TIMEOUT_MS = "pause_timeout_ms";
    private static final String KEY_MAX_PAUSE_MS = "max_pause_ms";
    private static final String KEY_MAX_DURATION_MS = "max_duration_ms";
    private static final String KEY_RECORD_PREFIX = "record_prefix";
    private static final String KEY_RECORD_SUFFIX = "record_suffix";
    private static final String KEY_BULBUL_TEMP_PREFIX = "bulbul_temp_prefix";
    private static final String KEY_SAARAS_MODEL = "saaras_model";
    private static final String KEY_SAARAS_MODE = "saaras_mode";
    private static final String KEY_BULBUL_MODEL = "bulbul_model";
    private static final String KEY_DEFAULT_LANGUAGE = "default_language";
    private static final String KEY_LANGUAGE_CODE = "language_code";
    private static final String KEY_RECOGNITION_PROVIDER = "recognition_provider";
    private static final String KEY_DEFAULT_PLATFORM = "default_platform";
    private static final String KEY_STOP_WORDS = "stop_words";
    private static final String KEY_WHATSAPP_TIMEOUT_MS = "whatsapp_timeout_ms";
    private static final String KEY_MAX_CONFIRMATION_RETRIES = "max_confirmation_retries";
    private static final String KEY_CONFIRMATION_TIMEOUT_MS = "confirmation_timeout_ms";
    private static final String KEY_WHATSAPP_PACKAGE = "whatsapp_package";
    private static final String KEY_AUDIO_MIME_TYPE = "audio_mime_type";
    private static final String KEY_MULTIPART_BUFFER_SIZE = "multipart_buffer_size";
    private static final String KEY_VOICE_CALL_KEYWORDS = "voice_call_keywords";
    private static final String KEY_VIDEO_CALL_KEYWORDS = "video_call_keywords";
    private static final String KEY_OPEN_CHAT_KEYWORDS = "open_chat_keywords";
    private static final String KEY_FIND_KEYWORDS = "find_keywords";
    private static final String KEY_CANCEL_KEYWORDS = "cancel_keywords";

    private static final String KEY_CALL_KEYWORDS = "call_keywords";
    private static final String KEY_NEGATION_KEYWORDS = "negation_keywords";
    private static final String KEY_RELATIONSHIP_KEYWORDS = "relationship_keywords";

    private static SpeechConfiguration instance;
    private final Context context;
    private final SharedPreferences prefs;

    private SpeechConfiguration(Context context) {
        System.err.println("SpeechConfiguration constructor called with context=" + context);
        this.context = context.getApplicationContext();
        this.prefs = this.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        loadDefaults();
    }

    public static synchronized SpeechConfiguration getInstance(Context context) {
        System.out.println("getInstance called with context=" + context);
        if (instance == null) {
            if (context != null) {
                instance = new SpeechConfiguration(context);
            }
        }
        return instance;
    }

    private void loadDefaults() {
        if (prefs.getString(KEY_BASE_URL, null) == null) {
            prefs.edit().putString(KEY_BASE_URL, "http://127.0.0.1:4319").apply();
        }
        if (prefs.getInt(KEY_TIMEOUT_MS, -1) == -1) {
            prefs.edit().putInt(KEY_TIMEOUT_MS, 10000).apply();
        }
        if (prefs.getInt(KEY_MAX_RETRIES, -1) == -1) {
            prefs.edit().putInt(KEY_MAX_RETRIES, 3).apply();
        }
        if (prefs.getLong(KEY_INITIAL_BACKOFF_MS, -1) == -1) {
            prefs.edit().putLong(KEY_INITIAL_BACKOFF_MS, 100L).apply();
        }
        if (prefs.getInt(KEY_SAMPLE_RATE, -1) == -1) {
            prefs.edit().putInt(KEY_SAMPLE_RATE, 16000).apply();
        }
        if (prefs.getInt(KEY_CHANNEL_CONFIG, -1) == -1) {
            prefs.edit().putInt(KEY_CHANNEL_CONFIG, 1).apply(); // CHANNEL_IN_MONO
        }
        if (prefs.getInt(KEY_AUDIO_FORMAT, -1) == -1) {
            prefs.edit().putInt(KEY_AUDIO_FORMAT, 2).apply(); // ENCODING_PCM_16BIT
        }
        if (prefs.getInt(KEY_BUFFER_DURATION_MS, -1) == -1) {
            prefs.edit().putInt(KEY_BUFFER_DURATION_MS, 200).apply();
        }
        if (prefs.getInt(KEY_SILENCE_THRESHOLD, -1) == -1) {
            prefs.edit().putInt(KEY_SILENCE_THRESHOLD, 128).apply();
        }
        if (prefs.getInt(KEY_INITIAL_SILENCE_MS, -1) == -1) {
            prefs.edit().putInt(KEY_INITIAL_SILENCE_MS, 600).apply();
        }
        if (prefs.getInt(KEY_PAUSE_TIMEOUT_MS, -1) == -1) {
            prefs.edit().putInt(KEY_PAUSE_TIMEOUT_MS, 900).apply();
        }
        if (prefs.getInt(KEY_MAX_PAUSE_MS, -1) == -1) {
            prefs.edit().putInt(KEY_MAX_PAUSE_MS, 2500).apply();
        }
        if (prefs.getInt(KEY_MAX_DURATION_MS, -1) == -1) {
            prefs.edit().putInt(KEY_MAX_DURATION_MS, 60000).apply();
        }
        if (prefs.getString(KEY_RECORD_PREFIX, null) == null) {
            prefs.edit().putString(KEY_RECORD_PREFIX, "saath_record_").apply();
        }
        if (prefs.getString(KEY_RECORD_SUFFIX, null) == null) {
            prefs.edit().putString(KEY_RECORD_SUFFIX, ".wav").apply();
        }
        if (prefs.getString(KEY_BULBUL_TEMP_PREFIX, null) == null) {
            prefs.edit().putString(KEY_BULBUL_TEMP_PREFIX, "bulbul_temp_").apply();
        }
        if (prefs.getString(KEY_SAARAS_MODEL, null) == null) {
            prefs.edit().putString(KEY_SAARAS_MODEL, "saaras:v4").apply();
        }
        if (prefs.getString(KEY_SAARAS_MODE, null) == null) {
            prefs.edit().putString(KEY_SAARAS_MODE, "transcribe").apply();
        }
        if (prefs.getString(KEY_BULBUL_MODEL, null) == null) {
            prefs.edit().putString(KEY_BULBUL_MODEL, "bulbul:v3").apply();
        }
        if (prefs.getString(KEY_DEFAULT_LANGUAGE, null) == null) {
            prefs.edit().putString(KEY_DEFAULT_LANGUAGE, "hi-IN").apply();
        }
        if (prefs.getLong(KEY_WHATSAPP_TIMEOUT_MS, -1) == -1) {
            prefs.edit().putLong(KEY_WHATSAPP_TIMEOUT_MS, 15000L).apply();
        }
        if (prefs.getInt(KEY_MAX_CONFIRMATION_RETRIES, -1) == -1) {
            prefs.edit().putInt(KEY_MAX_CONFIRMATION_RETRIES, 2).apply();
        }
        if (prefs.getInt(KEY_CONFIRMATION_TIMEOUT_MS, -1) == -1) {
            prefs.edit().putInt(KEY_CONFIRMATION_TIMEOUT_MS, 5000).apply();
        }
        if (prefs.getString(KEY_AUDIO_MIME_TYPE, null) == null) {
            prefs.edit().putString(KEY_AUDIO_MIME_TYPE, "audio/wav").apply();
        }
        if (prefs.getInt(KEY_MULTIPART_BUFFER_SIZE, -1) == -1) {
            prefs.edit().putInt(KEY_MULTIPART_BUFFER_SIZE, 8192).apply();
        }
        if (prefs.getString(KEY_WHATSAPP_PACKAGE, null) == null) {
            prefs.edit().putString(KEY_WHATSAPP_PACKAGE, "com.whatsapp").apply();
        }
        if (prefs.getString(KEY_CALL_KEYWORDS, null) == null) {
            prefs.edit().putString(KEY_CALL_KEYWORDS, "call").apply();
        }
        if (prefs.getString(KEY_NEGATION_KEYWORDS, null) == null) {
            prefs.edit().putString(KEY_NEGATION_KEYWORDS, "नहीं,না,no,don").apply();
        }
        if (prefs.getString(KEY_RELATIONSHIP_KEYWORDS, null) == null) {
            prefs.edit().putString(KEY_RELATIONSHIP_KEYWORDS, "बेटे,बेटा,माँ,माता,पिता,पिताजी,दादा,दादी,नाना,नानी,भाई,बहन,पत्नी,पति,मित्र,दोस्त,son,daughter,mother,father,brother,sister,wife,husband,friend,student,ছেলে,কন্যা,মা,বাবা,পিতা,দাদা,দিদা,নানা,নানী,ভাই,বোন,স্ত্রী,স্বামী,বন্ধু,শিক্ষার্থী,ছেলের").apply();
        }
        if (prefs.getString(KEY_STOP_WORDS, null) == null) {
            prefs.edit().putString(KEY_STOP_WORDS, "mere,কি,ka,ke,ko,par,mein,se,aur,bhi,amar,er,ke,te,e,ar,na,मेरे,কি,আমার").apply();
        }
        if (prefs.getString(KEY_DEFAULT_PLATFORM, null) == null) {
            prefs.edit().putString(KEY_DEFAULT_PLATFORM, "whatsapp").apply();
        }
        if (prefs.getString(KEY_FIND_KEYWORDS, null) == null) {
            prefs.edit().putString(KEY_FIND_KEYWORDS, "find,ঢুঁঢ়ো,খুঁজে,ढूँढो").apply();
        }
        if (prefs.getString(KEY_OPEN_CHAT_KEYWORDS, null) == null) {
            prefs.edit().putString(KEY_OPEN_CHAT_KEYWORDS, "chat,চ্যাট,चैट,খোলো,খুলে,খুলো,খোলে,দাও,open,खोलो,kholo,খোলনা").apply();
        }
        if (prefs.getString(KEY_VOICE_CALL_KEYWORDS, null) == null) {
            prefs.edit().putString(KEY_VOICE_CALL_KEYWORDS, "কল,voice call").apply();
        }
        if (prefs.getString(KEY_VIDEO_CALL_KEYWORDS, null) == null) {
            prefs.edit().putString(KEY_VIDEO_CALL_KEYWORDS, "ভিডিও কল,video call").apply();
        }
        if (prefs.getString(KEY_CANCEL_KEYWORDS, null) == null) {
            prefs.edit().putString(KEY_CANCEL_KEYWORDS, "cancel,বাতিল,রद्द").apply();
        }
    }

    public String getBaseUrl() { return prefs.getString(KEY_BASE_URL, "http://127.0.0.1:4319"); }
    public int getTimeoutMs() { return prefs.getInt(KEY_TIMEOUT_MS, 10000); }
    public int getMaxRetries() { return prefs.getInt(KEY_MAX_RETRIES, 3); }
    public long getInitialBackoffMs() { return prefs.getLong(KEY_INITIAL_BACKOFF_MS, 100L); }
    public int getSampleRate() { return prefs.getInt(KEY_SAMPLE_RATE, 16000); }
    public int getChannelConfig() { return prefs.getInt(KEY_CHANNEL_CONFIG, 1); }
    public int getAudioFormat() { return prefs.getInt(KEY_AUDIO_FORMAT, 2); }
    public int getBufferDurationMs() { return prefs.getInt(KEY_BUFFER_DURATION_MS, 200); }
    public int getSilenceThreshold() { return prefs.getInt(KEY_SILENCE_THRESHOLD, 128); }
    public int getInitialSilenceMs() { return prefs.getInt(KEY_INITIAL_SILENCE_MS, 600); }
    public int getPauseTimeoutMs() { return prefs.getInt(KEY_PAUSE_TIMEOUT_MS, 900); }
    public int getMaxPauseMs() { return prefs.getInt(KEY_MAX_PAUSE_MS, 2500); }
    public int getMaxDurationMs() { return prefs.getInt(KEY_MAX_DURATION_MS, 60000); }
    public String getRecordFilePrefix() { return prefs.getString(KEY_RECORD_PREFIX, "saath_record_"); }
    public String getRecordFileSuffix() { return prefs.getString(KEY_RECORD_SUFFIX, ".wav"); }
    public String getBulbulTempPrefix() { return prefs.getString(KEY_BULBUL_TEMP_PREFIX, "bulbul_temp_"); }
    public String getSaarasModel() { return prefs.getString(KEY_SAARAS_MODEL, "saaras:v4"); }
    public String getSaarasMode() { return prefs.getString(KEY_SAARAS_MODE, "transcribe"); }
    public String getBulbulModel() { return prefs.getString(KEY_BULBUL_MODEL, "bulbul:v3"); }
    public String getDefaultPlatform() {
        String val = prefs.getString(KEY_DEFAULT_PLATFORM, "whatsapp");
        System.err.println("getDefaultPlatform returning: " + val);
        return val;
    }
    public String getDefaultLanguage() { return prefs.getString(KEY_DEFAULT_LANGUAGE, "hi-IN"); }
    public void setLanguageCode(String languageCode) {
        prefs.edit().putString(KEY_LANGUAGE_CODE, languageCode).apply();
    }
    public String getLanguageCode() { return prefs.getString(KEY_LANGUAGE_CODE, "hi-IN"); }
    public String getRecognitionProvider() { return prefs.getString(KEY_RECOGNITION_PROVIDER, "saaras"); }
    public void setRecognitionProvider(String recognitionProvider) {
        prefs.edit().putString(KEY_RECOGNITION_PROVIDER, recognitionProvider).apply();
    }
    public Set<String> getStopWords() {
        String raw = prefs.getString(KEY_STOP_WORDS, "");
        if (raw == null || raw.isEmpty()) return Collections.emptySet();
        return new HashSet<>(Arrays.asList(raw.split("\\s*,\\s*")));
    }
    public Set<String> getFindKeywords() { return parseKeywordSet(KEY_FIND_KEYWORDS); }
    public Set<String> getOpenChatKeywords() { return parseKeywordSet(KEY_OPEN_CHAT_KEYWORDS); }
    public Set<String> getCallKeywords() { return parseKeywordSet(KEY_CALL_KEYWORDS); }
    public Set<String> getVoiceCallKeywords() { return parseKeywordSet(KEY_VOICE_CALL_KEYWORDS); }
    public Set<String> getVideoCallKeywords() { return parseKeywordSet(KEY_VIDEO_CALL_KEYWORDS); }
    public Set<String> getCancelKeywords() { return parseKeywordSet(KEY_CANCEL_KEYWORDS); }
    public Set<String> getRelationshipKeywords() { return parseKeywordSet(KEY_RELATIONSHIP_KEYWORDS); }
    public Set<String> getNegationKeywords() { return parseKeywordSet(KEY_NEGATION_KEYWORDS); }
    public long getWhatsAppTimeoutMs() { return prefs.getLong(KEY_WHATSAPP_TIMEOUT_MS, 15000L); }
    public int getConfirmationTimeoutMs() { return prefs.getInt(KEY_CONFIRMATION_TIMEOUT_MS, 5000); }
    public String getAudioMimeType() { return prefs.getString(KEY_AUDIO_MIME_TYPE, "audio/wav"); }
    public int getMultipartBufferSize() { return prefs.getInt(KEY_MULTIPART_BUFFER_SIZE, 8192); }
    public String getWhatsAppPackageName() { return prefs.getString(KEY_WHATSAPP_PACKAGE, "com.whatsapp"); }
    public String getClarificationTemplate(String field, String language) {
        String raw = prefs.getString(KEY_CLARIFICATION_TEMPLATES,
            "{\"hi\":{\"recipient\":\"कृपया बताइए कि आप किससे बात करना चाहते हैं\",\"method\":\"कृपया बताइए कि आप किस माध्यम से कॉल करना चाहते हैं\"},"
            + "\"bn\":{\"recipient\":\"অনুগ্রহ করে বলুন আপনি কার সাথে কথা বলতে চান\",\"method\":\"অনুগ্রহ করে বলুন আপনি কোন মাধ্যমে কল করতে চান\"},"
            + "\"en\":{\"recipient\":\"Please tell me who you want to call\",\"method\":\"Please tell me which calling method you prefer\"}}");
        try {
            org.json.JSONObject root = new org.json.JSONObject(raw);
            org.json.JSONObject lang = root.optJSONObject(language != null ? language : "en");
            if (lang != null) {
                org.json.JSONObject fieldObj = lang.optJSONObject(field);
                if (fieldObj != null) {
                    return fieldObj.optString(field, "");
                }
            }
        } catch (Exception e) {
            // fallback below
        }
        return language != null ? language + ": please provide " + field : "please provide " + field;
    }
    private static final String KEY_CLARIFICATION_TEMPLATES = "clarification_templates";

    private Set<String> parseKeywordSet(String key) {
        String raw = prefs.getString(key, "");
        if (raw == null || raw.isEmpty()) return Collections.emptySet();
        return new HashSet<>(Arrays.asList(raw.split("\\s*,\\s*")));
    }
}