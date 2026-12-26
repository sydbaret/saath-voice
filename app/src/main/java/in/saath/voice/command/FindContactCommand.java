package in.saath.voice.command;
import in.saath.voice.contact.Contact;
import in.saath.voice.accessibility.SaathAccessibilityService;
import in.saath.voice.search.SearchResultClassification;
import in.saath.voice.search.SearchResultNode;
import in.saath.voice.search.WhatsAppSearchResultClassifier;
import in.saath.voice.config.SpeechConfiguration;
import java.util.List;
import java.util.Set;
public class FindContactCommand implements Command {
    private final Contact contact;
    private final SaathAccessibilityService accessibilityService;
    private List<SearchResultNode> lastNodes;
    public FindContactCommand(Contact contact, SaathAccessibilityService accessibilityService) {
        this.contact = contact;
        this.accessibilityService = accessibilityService;
    }
    public void setLastNodes(List<SearchResultNode> nodes) {
        this.lastNodes = nodes;
    }
    public SearchResultClassification getClassification() {
        if (lastNodes != null) {
            WhatsAppSearchResultClassifier classifier = new WhatsAppSearchResultClassifier();
            return classifier.classify(lastNodes);
        }
        return null;
    }
    @Override
    public boolean canHandle(String rawInput) {
        if (rawInput == null) return false;
        Set<String> keywords = SpeechConfiguration.getInstance(null).getFindKeywords();
        String lower = rawInput.toLowerCase();
        for (String kw : keywords) {
            if (lower.contains(kw)) return true;
        }
        return false;
    }
    @Override
    public void execute() {
        // Analyze and then initiate navigation if a contact is resolved.
        if (lastNodes != null) {
            getClassification();
        }
        // In a real flow, command parsing would have already resolved the contact
        // and triggered the FSM via SaathAccessibilityService.handleVoiceInput.
    }
}
