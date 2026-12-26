package in.saath.voice.language;

import android.app.LocaleManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.LocaleList;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;
import in.saath.voice.config.SpeechConfiguration;

public class LanguageManager {
    private final Context app;
    private final SharedPreferences prefs;
    private final SpeechConfiguration config;
    private final Runnable onLanguageChanged;

    public LanguageManager(Context context) {
        this(context, null);
    }

    public LanguageManager(Context context, SpeechConfiguration config) {
        this(context, config, () -> {});
    }

    public LanguageManager(Context context, SpeechConfiguration config, Runnable onLanguageChanged) {
        app = context.getApplicationContext();
        this.config = config;
        this.onLanguageChanged = onLanguageChanged;
        prefs = context.getSharedPreferences("lang_prefs", Context.MODE_PRIVATE);
    }

    private static Language supported(String code) {
        if ("as".equals(code)) return Language.ASSAMESE;
        if ("bn".equals(code)) return Language.BENGALI;
        if ("hi".equals(code)) return Language.HINDI;
        if ("en".equals(code)) return Language.ENGLISH;
        if ("kn".equals(code)) return Language.KANADA;
        if ("ta".equals(code)) return Language.TAMIL;
        if ("te".equals(code)) return Language.TELGU;
        if ("or".equals(code)) return Language.ODIA;
        if ("ml".equals(code)) return Language.MALYALAM;
        if ("pa".equals(code)) return Language.PUNJABI;
        return null;
    }

    public Language getCurrent() {
        Language saved = supported(prefs.getString("lang_code", null));
        if (saved != null) return saved;
        return Language.ENGLISH;
    }

    public String getCurrentCode() { return getCurrent().getCode(); }

    /** A supported Android app locale wins on restore. Otherwise use the stored choice, then English. */
    public void reconcile() {
        Language selected = getCurrent();
        if (Build.VERSION.SDK_INT >= 33) {
            LocaleList platform = app.getSystemService(LocaleManager.class).getApplicationLocales();
            Language restored = platform.isEmpty() ? null : supported(platform.get(0).getLanguage());
            if (restored != null) selected = restored;
        }
        setLanguage(selected);
    }

    public void setLanguage(Language language) {
        String code = language.getCode();
        String previous = prefs.getString("lang_code", null);
        if (!code.equals(previous)) {
            prefs.edit().putString("lang_code", code).apply();
            if (previous != null) onLanguageChanged.run();
        }
        if (config != null) config.setLanguageCode(code);
        if (Build.VERSION.SDK_INT >= 33) {
            LocaleManager platform = app.getSystemService(LocaleManager.class);
            LocaleList active = platform.getApplicationLocales();
            if (active.isEmpty() || !code.equals(active.get(0).getLanguage())) {
                platform.setApplicationLocales(LocaleList.forLanguageTags(code + "-IN"));
            }
        } else {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(code));
        }
    }
}
