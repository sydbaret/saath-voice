package in.saath.voice.language;
public enum Language {
    ENGLISH("en", "English"),
    HINDI("hi", "Hindi"),
    BENGALI("bn", "Bengali");
    private final String code;
    private final String displayName;
    Language(String code, String displayName) {
        this.code = code;
        this.displayName = displayName;
    }
    public String getCode() { return code; }
    public String getDisplayName() { return displayName; }
}
