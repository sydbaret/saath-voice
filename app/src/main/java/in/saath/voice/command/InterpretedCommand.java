package in.saath.voice.command;

public class InterpretedCommand {
    private final CommandType action;
    private final String contactName;
    private final String relationship;
    private final boolean isNegated;
    private final String platform;
    private final String rawInput;
    private final String languageHint;

    public InterpretedCommand(CommandType action, String contactName, String relationship,
                              boolean isNegated, String platform, String rawInput, String languageHint) {
        this.action = action;
        this.contactName = contactName;
        this.relationship = relationship;
        this.isNegated = isNegated;
        this.platform = platform;
        this.rawInput = rawInput;
        this.languageHint = languageHint;
    }

    public CommandType getAction() { return action; }
    public String getContactName() { return contactName; }
    public String getRelationship() { return relationship; }
    public boolean isNegated() { return isNegated; }
    public String getPlatform() { return platform; }
    public String getRawInput() { return rawInput; }
    public String getLanguageHint() { return languageHint; }

    @Override
    public String toString() {
        return "InterpretedCommand{action=" + action + ", contactName=" + contactName +
               ", relationship=" + relationship + ", negated=" + isNegated +
               ", platform=" + platform + ", rawInput=" + rawInput + ", lang=" + languageHint + "}";
    }
}
