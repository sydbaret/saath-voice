package in.saath.voice.conversation;
public class ConfirmationResult {
    public enum Outcome { CONFIRMED, DENIED, CANCELLED, AMBIGUOUS, RETRY }
    private final Outcome outcome;
    private final String normalizedText;
    public ConfirmationResult(Outcome outcome, String normalizedText) {
        this.outcome = outcome;
        this.normalizedText = normalizedText;
    }
    public Outcome getOutcome() { return outcome; }
    public String getNormalizedText() { return normalizedText; }
}
