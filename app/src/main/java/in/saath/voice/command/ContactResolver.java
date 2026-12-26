package in.saath.voice.command;
import in.saath.voice.contact.Contact;
import in.saath.voice.contact.ContactRepository;
import in.saath.voice.config.SpeechConfiguration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
public class ContactResolver {
    private final SpeechConfiguration config;
    private final Set<String> relationshipKeywords;
    public ContactResolver() {
        this.config = SpeechConfiguration.getInstance(null);
        this.relationshipKeywords = config.getRelationshipKeywords();
    }
    public ResolutionResult resolve(InterpretedCommand command, ContactRepository repository) {
        if (command == null) {
            return new ResolutionResult(List.of(), "Command is null", false, true, false);
        }
        if (command.getAction() == CommandType.UNKNOWN) {
            return new ResolutionResult(List.of(),
                "Action is unclear. Please clarify what you want to do.", true, false, true);
        }
        List<Contact> all = repository.loadAll();
        List<Contact> matches = new ArrayList<>();
        String name = command.getContactName();
        String rel = command.getRelationship();
        boolean negated = command.isNegated();
        for (Contact c : all) {
            boolean nameMatch = false;
            if (name != null && !name.isEmpty()) {
                nameMatch = matchesName(name, c);
            }
            boolean relMatch = false;
            if (rel != null && !rel.isEmpty()) {
                relMatch = matchesRelationship(rel, c);
            }
            if ((nameMatch || relMatch) && !negated) {
                matches.add(c);
            }
        }
        if (matches.isEmpty()) {
            return new ResolutionResult(List.of(),
                "No contact matched your request. Would you like to teach a new name?",
                false, true, false);
        }
        if (matches.size() > 1) {
            return new ResolutionResult(matches,
                "Multiple contacts match. Please select the intended person.",
                true, false, false);
        }
        return new ResolutionResult(matches, "Contact resolved successfully.", false, false, false);
    }
    private String stripScriptSuffix(String s) {
        if (s == null) return s;
        s = s.trim();
        while (s.length() > 1 && (s.codePointAt(s.length() - 1) >= 0x0900 && s.codePointAt(s.length() - 1) <= 0x09FF)) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }
    private boolean matchesName(String name, Contact c) {
        String target = stripScriptSuffix(normalize(name));
        String exact = stripScriptSuffix(normalize(c.getExactName()));
        String spoken = stripScriptSuffix(normalize(c.getSpokenName()));
        for (String nick : c.getNicknamesList()) {
            if (normalize(nick).equals(target)) return true;
        }
        if (exact.equals(target) || spoken.equals(target)) return true;
        if (exact.contains(target) || spoken.contains(target)) return true;
        return false;
    }
    private boolean matchesRelationship(String rel, Contact c) {
        String target = normalize(rel);
        String rels = normalize(c.getRelationships());
        if (rels.contains(target)) return true;
        if (relationshipKeywords.contains(target)) {
            String[] parts = rels.split("\\s*,\\s*");
            for (String p : parts) {
                if (normalize(p).equals(target)) return true;
            }
        }
        return false;
    }
    private String normalize(String s) {
        if (s == null) return "";
        s = s.trim().toLowerCase();
        s = s.replaceAll("\\s+", " ");
        s = s.replaceAll("[aeiou]$", "");
        s = s.replaceAll("[rsktpmnldgjbch]$", "");
        s = s.replaceAll("[aeiouy]$", "");
        return s.trim();
    }
}
