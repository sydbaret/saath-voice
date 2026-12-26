package in.saath.voice.language;

import android.app.LocaleManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.LocaleList;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.test.core.app.ApplicationProvider;
import in.saath.voice.config.SpeechConfiguration;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {29, 34}, qualifiers = "en-rUS")
public class LanguageManagerTest {
    private LanguageManager manager;
    private Context context;
    private SharedPreferences prefs;
    private SpeechConfiguration config;

    @Before public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        prefs = context.getSharedPreferences("lang_prefs", Context.MODE_PRIVATE);
        assertTrue(prefs.edit().clear().commit());
        config = new SpeechConfiguration(context);
        manager = new LanguageManager(context, config);
    }

    @Test public void defaultLanguage_isHindi() {
        assertFalse(prefs.contains("lang_code"));
        assertEquals(Language.HINDI, manager.getCurrent());
    }

    @Test public void setBengali_updatesPreference() {
        manager.setLanguage(Language.HINDI);
        assertEquals("hi", prefs.getString("lang_code", null));
        manager.setLanguage(Language.BENGALI);
        assertEquals(Language.BENGALI, manager.getCurrent());
        assertEquals("bn", prefs.getString("lang_code", null));
        assertEquals("bn-IN", config.getLanguageCode());
        LanguageManager recreated = new LanguageManager(context, new SpeechConfiguration(context));
        recreated.reconcile();
        assertEquals(Language.BENGALI, recreated.getCurrent());
        assertEquals("bn-IN", new SpeechConfiguration(context).getLanguageCode());
    }

    @Test @Config(sdk = 29, qualifiers = "bn-rIN")
    public void firstLaunchBengaliDeviceBeforeAndroid13() {
        manager.reconcile();
        assertEquals(Language.BENGALI, manager.getCurrent());
        assertEquals("bn", AppCompatDelegate.getApplicationLocales().get(0).getLanguage());
        assertEquals("bn-IN", config.getLanguageCode());
    }

    @Test @Config(sdk = 34)
    public void platformLocaleWinsOverRestoredPreferences() {
        manager.setLanguage(Language.HINDI);
        LocaleManager platform = context.getSystemService(LocaleManager.class);
        platform.setApplicationLocales(LocaleList.forLanguageTags("bn-IN"));
        manager.reconcile();
        assertEquals("bn", manager.getCurrentCode());
        assertEquals("bn-IN", config.getLanguageCode());
        platform.setApplicationLocales(LocaleList.forLanguageTags("fr"));
        manager.reconcile();
        assertEquals("bn", platform.getApplicationLocales().get(0).getLanguage());
        assertEquals("bn-IN", config.getLanguageCode());
    }
}
