package in.saath.voice.language;
import android.content.Context;
import android.content.SharedPreferences;
public class LanguageManager {
    private static final String PREF = "lang_prefs";
    private final SharedPreferences prefs;
    public LanguageManager(Context context) {
        prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE);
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
    }
}
