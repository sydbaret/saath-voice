package in.saath.voice.language;
public enum Language {
    ENGLISH("en", "English"),
    HINDI("hi", "Hindi"),
    BENGALI("bn", "Bengali"),
    KANADA("kn", "Kanada"),
    TAMIL("ta", "Tamil"),
    TELGU("te", "Telgu"),
    ODIA("or", "Odia"),
    MALYALAM("ml", "Malyalam"),
    PUNJABI("pa", "Punjabi"),
    ASSAMESE("as", "Assamese");
    private final String code;
    private final String displayName;
    Language(String code, String displayName) {
        this.code = code;
        this.displayName = displayName;
    }
    public String getCode() { return code; }
    public String getDisplayName() { return displayName; }
}
