package in.saath.voice.command;

import in.saath.voice.contact.Contact;
import in.saath.voice.contact.ContactRepository;
import in.saath.voice.speech.SpeechResultListener;
import in.saath.voice.speech.SpeechRecognizer;
import in.saath.voice.command.ResolutionResult;
import in.saath.voice.config.SpeechConfiguration;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.HashSet;

public class CommandParser {
    private final ContactRepository contactRepository;
    private final SpeechRecognizer speechRecognizer;
    private final ContactResolver contactResolver;
    private final SpeechConfiguration config;
    private final Set<String> stopWords;
    private final Set<String> findKeywords;
    private final Set<String> openChatKeywords;
    private final Set<String> callKeywords;
    private final Set<String> voiceCallKeywords;
    private final Set<String> videoCallKeywords;
    private final Set<String> cancelKeywords;
    private final Set<String> relationshipKeywords;
    private final Set<String> negationKeywords;

    public CommandParser(ContactRepository contactRepository, SpeechRecognizer speechRecognizer) {
        this.contactRepository = contactRepository;
        this.speechRecognizer = speechRecognizer;
        this.contactResolver = new ContactResolver();
        this.config = SpeechConfiguration.getInstance(null);
        this.stopWords = config.getStopWords();
        this.findKeywords = config.getFindKeywords();
        this.openChatKeywords = config.getOpenChatKeywords();
        this.callKeywords = config.getCallKeywords();
        this.voiceCallKeywords = config.getVoiceCallKeywords();
        this.videoCallKeywords = config.getVideoCallKeywords();
        this.cancelKeywords = config.getCancelKeywords();
        this.relationshipKeywords = config.getRelationshipKeywords();
        this.negationKeywords = config.getNegationKeywords();
    }

    public InterpretedCommand parse(String rawInput) {
        if (rawInput == null || rawInput.trim().isEmpty()) {
            return new InterpretedCommand(CommandType.UNKNOWN, null, null, false, null, rawInput, "unknown");
        }
        String lower = rawInput.toLowerCase();
        boolean negated = containsAny(lower, negationKeywords);
        boolean isCancel = containsAny(lower, cancelKeywords);
        if (isCancel) {
            return new InterpretedCommand(CommandType.CANCEL, null, null, true, null, rawInput, "unknown");
        }
        String contactName = extractName(rawInput, lower);
        String relationship = extractRelationship(lower);
        String platform = extractPlatform(lower);
        String langHint = detectLanguageHint(lower);
        CommandType action = detectAction(lower);
        if (action == CommandType.UNKNOWN) {
            return new InterpretedCommand(CommandType.UNKNOWN, null, null, negated, platform, rawInput, langHint);
        }
        return new InterpretedCommand(action, contactName, relationship, negated, platform, rawInput, langHint);
    }

    public ResolutionResult resolve(String rawInput) {
        InterpretedCommand cmd = parse(rawInput);
        if (cmd.getAction() == CommandType.UNKNOWN) {
            return new ResolutionResult(Collections.emptyList(), "Action is unclear. Please clarify what you want to do.", false, false, true);
        }
        if (cmd.getAction() == CommandType.CANCEL) {
            return new ResolutionResult(Collections.emptyList(), "Cancelled.", false, false, false);
        }
        return contactResolver.resolve(cmd, contactRepository);
    }

    public void handleVoiceInput(String rawInput, SpeechResultListener listener) {
        InterpretedCommand cmd = parse(rawInput);
        if (cmd.getAction() == CommandType.UNKNOWN) {
            listener.onError("Unknown command: " + rawInput);
            return;
        }
        if (cmd.getAction() == CommandType.CANCEL) {
            listener.onResult("Cancelled.");
            return;
        }
        ResolutionResult res = contactResolver.resolve(cmd, contactRepository);
        if (res.needsClarification()) {
            listener.onError(res.getStatusMessage());
            return;
        }
        if (res.needsTeach()) {
            listener.onError(res.getStatusMessage() + " Teach another name?");
            return;
        }
        if (res.needsUserSelection()) {
            listener.onError(res.getStatusMessage() + " Please select a contact.");
            return;
        }
        Contact match = res.getMatches().isEmpty() ? null : res.getMatches().get(0);
        if (match == null) {
            listener.onError("Could not resolve contact.");
            return;
        }
        String msg = buildResultMessage(cmd, match);
        listener.onResult(msg);
    }

    private CommandType detectAction(String lower) {
        if (containsAny(lower, videoCallKeywords)) return CommandType.VIDEO_CALL;
        if (containsAny(lower, voiceCallKeywords)) return CommandType.VOICE_CALL;
        if (containsAny(lower, callKeywords)) return CommandType.CALL;
        if (containsAny(lower, findKeywords)) return CommandType.FIND;
        if (containsAny(lower, openChatKeywords)) return CommandType.OPEN_CHAT;
        return CommandType.UNKNOWN;
    }

    private String extractName(String raw, String lower) {
        String[] tokens = raw.split("\\s+");
        for (String t : tokens) {
            String clean = t.replaceAll("[^a-zA-Z0-9\\u0900-\\u097F\\u0980-\\u09FF\\u09F0-\\u09F9]", "");
            if (clean.length() <= 2) continue;
            String lc = clean.toLowerCase();
            if (stopWords.contains(lc)) continue;
            if (containsAny(lc, findKeywords)) continue;
            if (containsAny(lc, openChatKeywords)) continue;
            if (containsAny(lc, callKeywords)) continue;
            if (containsAny(lc, voiceCallKeywords)) continue;
            if (containsAny(lc, videoCallKeywords)) continue;
            if (containsAny(lc, cancelKeywords)) continue;
            if (containsAny(lc, relationshipKeywords)) continue;
            if (lc.equals("whatsapp") || lc.equals("chat") || lc.equals("call") || lc.equals("find") || lc.equals("open")) continue;
            return clean;
        }
        return null;
    }

    private String extractRelationship(String lower) {
        String[] tokens = lower.split("\\s+");
        for (String t : tokens) {
            String clean = t.replaceAll("[^a-zA-Z0-9\\u0900-\\u097F\\u0980-\\u09FF\\u09F0-\\u09F9]", "");
            String lc = clean.toLowerCase();
            if (stopWords.contains(lc) || clean.isEmpty()) continue;
            if (containsAny(lc, relationshipKeywords)) {
                return clean;
            }
        }
        return null;
    }

    private String extractPlatform(String lower) {
        String platform = config.getDefaultPlatform();
        if (platform == null) return null;
        if (lower.contains(platform)) return platform;
        return null;
    }

    private String detectLanguageHint(String lower) {
        if (lower.matches(".*[\\u0900-\\u097F].*")) return "hi";
        if (lower.matches(".*[\\u0980-\\u09FF].*")) return "bn";
        if (lower.matches(".*[a-z].*")) return "en";
        return "unknown";
    }

    private boolean containsAny(String text, Set<String> keywords) {
        for (String kw : keywords) {
            if (text.contains(kw)) return true;
        }
        return false;
    }

    private String buildResultMessage(InterpretedCommand cmd, Contact match) {
        StringBuilder sb = new StringBuilder();
        sb.append("Action: ").append(cmd.getAction());
        if (cmd.getContactName() != null && !cmd.getContactName().isEmpty()) {
            sb.append(", name: ").append(cmd.getContactName());
        }
        if (cmd.getRelationship() != null && !cmd.getRelationship().isEmpty()) {
            sb.append(", relationship: ").append(cmd.getRelationship());
        }
        if (cmd.getPlatform() != null) {
            sb.append(", platform: ").append(cmd.getPlatform());
        }
        sb.append(", resolved to: ").append(match.getExactName());
        return sb.toString();
    }
}
