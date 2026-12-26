package in.saath.voice.contact;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.SharedPreferences.Editor;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;

public class ContactRepository {
    private static final String PREF_NAME = "contact_prefs";
    private static final String KEY_EXACT = "exact_name";
    private static final String KEY_SPOKEN = "spoken_name";
    private static final String KEY_HINDI = "hindi_pron";
    private static final String KEY_BENGALI = "bengali_pron";
    private static final String KEY_CONTACTS_JSON = "contacts_json";
    private final SharedPreferences prefs;
    private final Editor editor;
    private final Gson gson = new Gson();
    public ContactRepository(Context context) {
        prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        editor = prefs.edit();
        try {
            migrateLegacy();
        } catch (RuntimeException e) {
            // Context may be a mock in unit tests; skip legacy migration.
        }
    }
    public void migrateLegacy() {
        String exact = prefs.getString(KEY_EXACT, null);
        if (exact != null) {
            Contact legacy = new Contact();
            legacy.setExactName(exact);
            legacy.setSpokenName(prefs.getString(KEY_SPOKEN, ""));
            legacy.setHindiPronunciation(prefs.getString(KEY_HINDI, ""));
            legacy.setBengaliPronunciation(prefs.getString(KEY_BENGALI, ""));
            legacy.ensureId();
            save(legacy);
            editor.remove(KEY_EXACT).remove(KEY_SPOKEN).remove(KEY_HINDI).remove(KEY_BENGALI).apply();
        }
    }
    public void save(Contact contact) {
        contact.ensureId();
        List<Contact> contacts = loadAllFromJson();
        boolean found = false;
        for (int i = 0; i < contacts.size(); i++) {
            if (contacts.get(i).getId() != null && contacts.get(i).getId().equals(contact.getId())) {
                contacts.set(i, contact);
                found = true;
                break;
            }
        }
        if (!found) {
            contacts.add(contact);
        }
        String json = toJson(contacts);
        editor.putString(KEY_CONTACTS_JSON, json);
        editor.apply();
    }
    public Contact load() {
        List<Contact> contacts = loadAllFromJson();
        if (contacts != null && !contacts.isEmpty()) {
            return contacts.get(0);
        }
        return null;
    }
    public List<Contact> loadAll() {
        return loadAllFromJson();
    }
    public Contact loadById(String contactId) {
        List<Contact> contacts = loadAllFromJson();
        if (contacts != null) {
            for (Contact c : contacts) {
                if (c.getId() != null && c.getId().equals(contactId)) {
                    return c;
                }
            }
        }
        return null;
    }
    public List<String> getNicknames(String contactId) {
        Contact c = loadById(contactId);
        if (c != null) {
            return c.getNicknamesList();
        }
        return new ArrayList<>();
    }
    public void saveNicknames(String contactId, List<String> nicknames) {
        Contact c = loadById(contactId);
        if (c != null) {
            c.setNicknamesList(nicknames);
            save(c);
        }
    }
    public boolean hasNickname(String contactId, String nickname) {
        Contact c = loadById(contactId);
        if (c != null) {
            return c.hasNickname(nickname);
        }
        return false;
    }
    public boolean hasConflict(String contactId, String nickname) {
        return hasNickname(contactId, nickname);
    }
    public int delete(String contactId) {
        List<Contact> contacts = loadAllFromJson();
        if (contacts != null) {
            boolean removed = false;
            for (int i = 0; i < contacts.size(); i++) {
                if (contacts.get(i).getId() != null && contacts.get(i).getId().equals(contactId)) {
                    contacts.remove(i);
                    removed = true;
                    break;
                }
            }
            if (removed) {
                String json = toJson(contacts);
                editor.putString(KEY_CONTACTS_JSON, json);
                editor.apply();
            }
            return 1;
        }
        return 0;
    }
    public void clear() {
        editor.remove(KEY_CONTACTS_JSON).apply();
        editor.clear().apply();
    }
    private List<Contact> loadAllFromJson() {
        String json = prefs.getString(KEY_CONTACTS_JSON, null);
        if (json == null || json.isEmpty() || "[]".equals(json)) {
            return new ArrayList<>();
        }
        try {
            JsonArray arr = JsonParser.parseString(json).getAsJsonArray();
            List<Contact> list = new ArrayList<>();
            for (JsonElement elem : arr) {
                JsonObject obj = elem.getAsJsonObject();
                Contact c = new Contact();
                c.setId(obj.get("id").getAsString());
                c.setExactName(obj.get("exactName").getAsString());
                c.setSpokenName(obj.get("spokenName").getAsString());
                c.setHindiPronunciation(obj.get("hindiPronunciation").getAsString());
                c.setBengaliPronunciation(obj.get("bengaliPronunciation").getAsString());
                c.setNicknames(obj.get("nicknames").getAsString());
                c.setRelationships(obj.get("relationships").getAsString());
                c.setLanguageVariations(obj.get("languageVariations").getAsString());
                list.add(c);
            }
            return list;
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }
    private String toJson(List<Contact> contacts) {
        JsonArray arr = new JsonArray();
        try {
            for (Contact c : contacts) {
                JsonObject obj = new JsonObject();
                obj.addProperty("id", c.getId());
                obj.addProperty("exactName", c.getExactName());
                obj.addProperty("spokenName", c.getSpokenName());
                obj.addProperty("hindiPronunciation", c.getHindiPronunciation());
                obj.addProperty("bengaliPronunciation", c.getBengaliPronunciation());
                obj.addProperty("nicknames", c.getNicknames());
                obj.addProperty("relationships", c.getRelationships());
                obj.addProperty("languageVariations", c.getLanguageVariations());
                arr.add(obj);
            }
        } catch (Exception e) {
            return "[]";
        }
        return arr.toString();
    }
}
