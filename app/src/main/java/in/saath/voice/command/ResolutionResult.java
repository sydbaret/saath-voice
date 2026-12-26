package in.saath.voice.command;
import in.saath.voice.contact.Contact;
import java.util.List;
public class ResolutionResult {
    private final List<Contact> matches;
    private final String statusMessage;
    private final boolean needsUserSelection;
    private final boolean needsTeach;
    private final boolean needsClarification;
    public ResolutionResult(List<Contact> matches, String statusMessage,
                            boolean needsUserSelection, boolean needsTeach, boolean needsClarification) {
        this.matches = matches;
        this.statusMessage = statusMessage;
        this.needsUserSelection = needsUserSelection;
        this.needsTeach = needsTeach;
        this.needsClarification = needsClarification;
    }
    public List<Contact> getMatches() { return matches; }
    public String getStatusMessage() { return statusMessage; }
    public boolean needsUserSelection() { return needsUserSelection; }
    public boolean needsTeach() { return needsTeach; }
    public boolean needsClarification() { return needsClarification; }
}
