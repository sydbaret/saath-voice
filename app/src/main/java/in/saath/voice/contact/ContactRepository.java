package in.saath.voice.contact;
import android.content.Context;
import android.content.SharedPreferences;
public class ContactRepository {
    private static final String PREF_NAME = "contact_prefs";
    private static final String KEY_EXACT = "exact_name";
    private static final String KEY_SPOKEN = "spoken_name";
    private static final String KEY_HINDI = "hindi_pron";
    private static final String KEY_BENGALI = "bengali_pron";
    private final SharedPreferences prefs;
    public ContactRepository(Context context) {
        prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }
    public void save(Contact contact) {
        prefs.edit()
            .putString(KEY_EXACT, contact.getExactName())
            .putString(KEY_SPOKEN, contact.getSpokenName())
            .putString(KEY_HINDI, contact.getHindiPronunciation())
            .putString(KEY_BENGALI, contact.getBengaliPronunciation())
            .apply();
    }
    public Contact load() {
        String exact = prefs.getString(KEY_EXACT, null);
        if (exact == null) return null;
        Contact c = new Contact();
        c.setExactName(exact);
        c.setSpokenName(prefs.getString(KEY_SPOKEN, ""));
        c.setHindiPronunciation(prefs.getString(KEY_HINDI, ""));
        c.setBengaliPronunciation(prefs.getString(KEY_BENGALI, ""));
        return c;
    }
    public void clear() {
        prefs.edit().clear().apply();
    }
}
