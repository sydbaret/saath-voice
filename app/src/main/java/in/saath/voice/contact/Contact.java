package in.saath.voice.contact;

public class Contact {
    private String exactName;
    private String spokenName;
    private String hindiPronunciation;
    private String bengaliPronunciation;

    public Contact() {}

    public Contact(String exactName, String spokenName, String hindiPronunciation, String bengaliPronunciation) {
        this.exactName = exactName;
        this.spokenName = spokenName;
        this.hindiPronunciation = hindiPronunciation;
        this.bengaliPronunciation = bengaliPronunciation;
    }

    public String getExactName() { return exactName; }
    public void setExactName(String exactName) { this.exactName = exactName; }
    public String getSpokenName() { return spokenName; }
    public void setSpokenName(String spokenName) { this.spokenName = spokenName; }
    public String getHindiPronunciation() { return hindiPronunciation; }
    public void setHindiPronunciation(String hindiPronunciation) { this.hindiPronunciation = hindiPronunciation; }
    public String getBengaliPronunciation() { return bengaliPronunciation; }
    public void setBengaliPronunciation(String bengaliPronunciation) { this.bengaliPronunciation = bengaliPronunciation; }
}
