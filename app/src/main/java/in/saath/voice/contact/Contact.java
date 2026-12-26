package in.saath.voice.contact;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;

public class Contact {
    private String id;
    private String exactName;
    private String spokenName;
    private String hindiPronunciation;
    private String bengaliPronunciation;
    private String nicknames;
    private String relationships;
    private String languageVariations;

    public Contact() {
        this.nicknames = "";
        this.relationships = "";
        this.languageVariations = "";
    }

    public Contact(String exactName, String spokenName, String hindiPronunciation, String bengaliPronunciation) {
        this.exactName = exactName;
        this.spokenName = spokenName;
        this.hindiPronunciation = hindiPronunciation;
        this.bengaliPronunciation = bengaliPronunciation;
        this.nicknames = "";
        this.relationships = "";
        this.languageVariations = "";
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getExactName() { return exactName; }
    public void setExactName(String exactName) { this.exactName = exactName; }

    public String getSpokenName() { return spokenName; }
    public void setSpokenName(String spokenName) { this.spokenName = spokenName; }

    public String getHindiPronunciation() { return hindiPronunciation; }
    public void setHindiPronunciation(String hindiPronunciation) { this.hindiPronunciation = hindiPronunciation; }

    public String getBengaliPronunciation() { return bengaliPronunciation; }
    public void setBengaliPronunciation(String bengaliPronunciation) { this.bengaliPronunciation = bengaliPronunciation; }

    public String getNicknames() { return nicknames; }
    public void setNicknames(String nicknames) { this.nicknames = nicknames; }

    public String getRelationships() { return relationships; }
    public void setRelationships(String relationships) { this.relationships = relationships; }

    public String getLanguageVariations() { return languageVariations; }
    public void setLanguageVariations(String languageVariations) { this.languageVariations = languageVariations; }

    public void ensureId() {
        if (id == null || id.isEmpty()) {
            id = java.util.UUID.randomUUID().toString();
        }
    }

    public List<String> getNicknamesList() {
        List<String> list = new ArrayList<>();
        if (nicknames == null || nicknames.isEmpty()) return list;
        try {
            JsonArray arr = JsonParser.parseString(nicknames).getAsJsonArray();
            for (JsonElement elem : arr) {
                list.add(elem.getAsString());
            }
        } catch (Exception e) {
            // fallback to comma split
            String[] parts = nicknames.split(",");
            for (String p : parts) {
                if (!p.trim().isEmpty()) list.add(p.trim());
            }
        }
        return list;
    }

    public void setNicknamesList(List<String> list) {
        Gson gson = new Gson();
        this.nicknames = gson.toJson(list);
    }

    public void addNickname(String nickname) {
        List<String> list = getNicknamesList();
        String trimmed = nickname.trim();
        boolean found = false;
        for (String existing : list) {
            if (existing.equalsIgnoreCase(trimmed)) {
                found = true;
                break;
            }
        }
        if (!found) {
            list.add(trimmed);
            setNicknamesList(list);
        }
    }

    public void removeNickname(String nickname) {
        List<String> list = getNicknamesList();
        String trimmed = nickname.trim();
        list.removeIf(existing -> existing.equalsIgnoreCase(trimmed));
        setNicknamesList(list);
    }

    public boolean hasNickname(String nickname) {
        List<String> list = getNicknamesList();
        String trimmed = nickname.trim();
        for (String existing : list) {
            if (existing.equalsIgnoreCase(trimmed)) {
                return true;
            }
        }
        return false;
    }
}
