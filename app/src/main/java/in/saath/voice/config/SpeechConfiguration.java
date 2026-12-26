package in.saath.voice.config;

import android.content.Context;
import android.content.SharedPreferences;
import in.saath.voice.domain.command.CommandVocabulary;
import in.saath.voice.domain.command.VoiceVocabulary;
import org.json.JSONObject;
import java.util.Arrays;
import java.util.Locale;
import java.util.HashSet;
import java.util.Set;

public class SpeechConfiguration implements CommandVocabulary {
    private final SharedPreferences prefs;

    public SpeechConfiguration(Context context) {
        this.prefs = context.getSharedPreferences("speech_config", Context.MODE_PRIVATE);
    }

    // The bridge only accepts this profile. Do not inherit an obsolete or remote server URL.
    public String getBaseUrl() { return "https://127.0.0.1:4319/"; }
    public int getTimeoutMs() { return 15_000; }
    public int getSampleRate() { return 16_000; }
    public int getSilenceThreshold() { return bounded("silence_threshold", 500, 1, 32_766); }
    public int getMaxPauseMs() { return bounded("max_pause_ms", 1_000, 250, 2_000); }
    public int getMaxDurationMs() { return bounded("max_duration_ms", 30_000, 1_000, 30_000); }
    public String getSaarasModel() { return "saaras:v4"; }
    public String getSaarasMode() { return "transcribe"; }
    public String getBulbulModel() { return "bulbul:v3"; }

    private int bounded(String key, int fallback, int min, int max) {
        Object raw = prefs.getAll().get(key);
        return raw instanceof Integer value ? Math.max(min, Math.min(max, value)) : fallback;
    }

    public String getLanguageCode() { return prefs.getString("language_code", "hi-IN"); }
    public void setLanguageCode(String code) {
        String region = code.split("-")[0] + "-IN";
        if (!region.equals(getLanguageCode())) prefs.edit().putString("language_code", region).apply();
    }
    public String getRecognitionProvider() { return prefs.getString("recognition_provider", "android"); }
    public void setRecognitionProvider(String provider) {
        prefs.edit().putString("recognition_provider", provider).apply();
    }
    // A commit waits for preceding apply calls. Never rewrite a value captured before
    // switching threads because a newer decision could already have replaced it.
    @androidx.annotation.WorkerThread
    public void awaitProviderWrite() throws java.io.IOException {
        if (!prefs.edit().commit()) throw new java.io.IOException("Cannot persist speech preference");
    }
    public String getDefaultPlatform() { return prefs.getString("default_platform", "whatsapp"); }
    public Set<String> getStopWords() {
        return parseKeywords("stop_words",
            "मेरे,मेरी,मेरा,की,का,के,को,पर,करो,करना,कर,मुझे,mere,meri,mera,ka,ke,ki,ko,par,mein,se,aur,bhi,karo,my,on,please,to,for,the,"
                + "আমার,করো,কর,দাও,এ,amar,er,te,e,ar,কো,and,or,और,या,ও,আর,এবং,ya,"
                + "umm,ah,uh,hmm,well,like,you know,basically,sort of,actually,uhh,um,oh,okay okay,right");
    }
    public int getWhatsAppTimeoutMs() { return bounded("whatsapp_timeout_ms", 30_000, 1_000, 30_000); }
    public int getMaxConfirmationRetries() { return bounded("max_confirmation_retries", 2, 0, 2); }
    public int getConfirmationTimeoutMs() { return bounded("confirmation_timeout_ms", 10_000, 3_000, 15_000); }
    public Set<String> getVoiceCallKeywords() {
        return parseKeywords("voice_call_keywords",
            "voice,audio,voice call,audio call,वॉइस,वॉयस,आवाज़,ऑडियो,वॉइस कॉल,वॉयस कॉल,आवाज़ कॉल,ऑडियो कॉल,"
                + "ভয়েস,অডিও,ভয়েস কল,অডিও কল");
    }
    public Set<String> getVideoCallKeywords() {
        return parseKeywords("video_call_keywords",
            "ভিডিও,ভিডিও কল,video,video call,वीडियो,वीडियो कॉल");
    }
    public Set<String> getOpenChatKeywords() {
        return parseKeywords("open_chat_keywords",
            "chat,চ্যাট,चैट,খোলো,খুলে,খুলো,খোলে,open,खोलो,kholo,খোলনা");
    }
    public Set<String> getFindKeywords() {
        return parseKeywords("find_keywords",
            "find,search,ঢুঁঢ়ো,খুঁজে,খোঁজো,ढूँढो,ढूंढो,खोजो");
    }
    public Set<String> getCancelKeywords() {
        return parseKeywords("cancel_keywords",
            "cancel,stop,বাতিল,रद्द,থামো,रुको");
    }
    public Set<String> getCallKeywords() {
        return parseKeywords("call_keywords",
            "call,कॉल,কল");
    }
    public Set<String> getNegationKeywords() {
        return parseKeywords("negation_keywords",
            "नहीं,नही,मत,ना,না,no,not,don't,dont,do not,nahi,mat,nahin,nah,never,na,বন্ধ,রুকো");
    }
    public Set<String> getRelationshipKeywords() {
        return parseKeywords("relationship_keywords", VoiceVocabulary.DEFAULT_RELATIONSHIPS);
    }

    /** Null delegates to the selected Android string resources. */
    public String getClarificationTemplate(String field, String language) {
        String raw = prefs.getString("clarification_templates", null);
        if (raw == null || field == null) return null;
        try {
            JSONObject root = new JSONObject(raw);
            String code = language != null ? language : getLanguageCode();
            JSONObject localized = root.optJSONObject(code);
            if (localized == null) localized = root.optJSONObject(code.split("-")[0]);
            if (localized == null) return null;
            Object value = localized.opt(field);
            if (value instanceof JSONObject nested) value = nested.opt(field);
            if (value instanceof String text && !text.trim().isEmpty()) return text;
        } catch (org.json.JSONException invalidTemplate) {
            // A malformed local override must not interrupt recognition.
        }
        return null;
    }

    private Set<String> parseKeywords(String key, String defaults) {
        // Older installs stored comma-separated words. Some releases used a StringSet.
        Object stored = prefs.getAll().get(key);
        if (isPreviousDefault(key, stored)) stored = null;
        Set<String> words = new HashSet<>();
        if (stored instanceof Set<?> items) {
            for (Object word : items) {
                if (word instanceof String text) words.add(text.trim().toLowerCase(Locale.ROOT));
            }
        } else {
            String raw = stored instanceof String text ? text : defaults;
            for (String word : raw.split(",")) words.add(word.trim().toLowerCase(Locale.ROOT));
        }
        words.remove("");
        return words;
    }

    private static boolean isPreviousDefault(String key, Object stored) {
        if (stored == null) return false;
        if (matchesDefault(stored, previousDefault(key))) return true;
        String previous = switch (key) {
            case "call_keywords" -> "call,कॉल";
            case "voice_call_keywords" -> "কল,voice call,वॉइस कॉल,ভয়েস কল";
            case "video_call_keywords" -> "ভিডিও কল,video call,वीडियो कॉल";
            default -> null;
        };
        return matchesDefault(stored, previous);
    }

    private static boolean matchesDefault(Object stored, String previous) {
        return previous != null && (previous.equals(stored) ||
            (stored instanceof Set<?> words && words.equals(new HashSet<>(Arrays.asList(previous.split(","))))));
    }

    // Early versions persisted the shipped defaults as if the user had configured them.
    // Recognize only those exact values, preserving custom and explicitly empty lists.
    private static String previousDefault(String key) {
        return switch (key) {
            case "call_keywords" -> "call";
            case "negation_keywords" -> "नहीं,না,no,don";
            case "relationship_keywords" -> "बेटे,बेटा,माँ,माता,पिता,पिताजी,दादा,दादी,नाना,नानी,भाई,बहन,पत्नी,पति,मित्र,दोस्त,son,daughter,mother,father,brother,sister,wife,husband,friend,student,ছেলে,কন্যা,মা,বাবা,পিতা,দাদা,দিদা,নানা,নানী,ভাই,বোন,স্ত্রী,স্বামী,বন্ধু,শিক্ষার্থী,ছেলের";
            case "stop_words" -> "mere,কি,ka,ke,ko,par,mein,se,aur,bhi,amar,er,ke,te,e,ar,na,मेरे,কি,আমার";
            case "find_keywords" -> "find,ঢুঁঢ়ো,খুঁজে,ढूँढो";
            case "open_chat_keywords" -> "chat,চ্যাট,चैट,খোলো,খুলে,খুলো,খোলে,দাও,open,खोलो,kholo,খোলনা";
            case "voice_call_keywords" -> "কল,voice call";
            case "video_call_keywords" -> "ভিডিও কল,video call";
            case "cancel_keywords" -> "cancel,বাতিল,রद्द";
            default -> null;
        };
    }
}
