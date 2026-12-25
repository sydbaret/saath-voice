package in.saath.voice.command;
import in.saath.voice.contact.Contact;
import in.saath.voice.contact.ContactRepository;
import in.saath.voice.speech.SpeechResultListener;
import in.saath.voice.speech.SpeechRecognizer;
public class CommandParser {
    private final ContactRepository contactRepository;
    private final SpeechRecognizer speechRecognizer;
    public CommandParser(ContactRepository contactRepository, SpeechRecognizer speechRecognizer) {
        this.contactRepository = contactRepository;
        this.speechRecognizer = speechRecognizer;
    }
    public void handleVoiceInput(String rawInput, SpeechResultListener listener) {
        if (rawInput == null || rawInput.trim().isEmpty()) {
            listener.onError("Empty input");
            return;
        }
        String lower = rawInput.toLowerCase();
        boolean isFindCommand = lower.contains("ढूँढो") || lower.contains("খুঁজে") || lower.contains("find") || lower.contains("whatsapp");
        if (isFindCommand) {
            Contact contact = contactRepository.load();
            if (contact != null && contact.getExactName() != null && !contact.getExactName().isEmpty()) {
                // In a full implementation, this would trigger the accessibility navigation.
                listener.onResult("Opening WhatsApp for " + contact.getExactName());
            } else {
                listener.onError("No contact saved. Please set up a contact first.");
            }
        } else {
            listener.onError("Unknown command");
        }
    }
}
