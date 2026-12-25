package in.saath.voice.command;
import in.saath.voice.contact.Contact;
public class FindContactCommand implements Command {
    private final Contact contact;
    public FindContactCommand(Contact contact) {
        this.contact = contact;
    }
    @Override
    public boolean canHandle(String rawInput) {
        return rawInput != null && (rawInput.toLowerCase().contains("ढूँढो") || rawInput.toLowerCase().contains("খুঁজে"));
    }
    @Override
    public void execute() {
        // Execute navigation via WhatsAppNavigator in full implementation
    }
}
