package in.saath.voice.language;
import android.content.Context;
import in.saath.voice.config.SpeechConfiguration;
import android.content.SharedPreferences;
public class LanguageManager {
    private static final String PREF = "lang_prefs";
    private final SharedPreferences prefs;
    private final SpeechConfiguration config;

    public LanguageManager(Context context) {
        this(context, null);
    }

    public LanguageManager(Context context, SpeechConfiguration config) {
        this.config = config;
        prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        if (config != null) config.setLanguageCode(getCurrentCode());
    }

    public boolean hasSelection() {
        return prefs.contains("lang_code");
    }
    public Language getCurrent() {
        String code = prefs.getString("lang_code", "hi");
        return "bn".equals(code) ? Language.BENGALI : Language.HINDI;
    }
    public String getCurrentCode() {
        return prefs.getString("lang_code", "hi");
    }
    public void setLanguage(Language lang) {
        prefs.edit().putString("lang_code", lang.getCode()).apply();
        if (config != null) config.setLanguageCode(lang.getCode());
    }
}
