package in.saath.voice.accessibility;
import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.util.Log;
import in.saath.voice.R;
import android.view.accessibility.AccessibilityEvent;
import in.saath.voice.command.CommandParser;
import in.saath.voice.command.CommandType;
import in.saath.voice.command.ContactResolver;
import in.saath.voice.command.InterpretedCommand;
import in.saath.voice.command.ResolutionResult;
import in.saath.voice.contact.Contact;
import in.saath.voice.contact.ContactRepository;
import in.saath.voice.speech.SpeechResultListener;
import in.saath.voice.speech.SpeechRecognizer;
import in.saath.voice.speech.SpeechProviderManager;
import in.saath.voice.language.LanguageManager;
import in.saath.voice.config.SpeechConfiguration;
import java.util.List;
import java.util.ArrayList;
public class SaathAccessibilityService extends AccessibilityService {
    private static final String TAG = "SaathAccessibility";
    private CommandParser commandParser;
    private ContactRepository contactRepository;
    private SpeechRecognizer speechRecognizer;
    private SpeechResultListener speechListener;
    private Context context;
    private WhatsAppNavigationFSM currentFSM;
    private Contact currentContact;
    public SaathAccessibilityService() {
    }
    public SaathAccessibilityService(CommandParser commandParser, ContactRepository contactRepository, SpeechRecognizer speechRecognizer, SpeechResultListener speechListener, Context context) {
        this.commandParser = commandParser;
        this.contactRepository = contactRepository;
        this.speechRecognizer = speechRecognizer;
        this.speechListener = speechListener;
        this.context = context;
    }
    @Override
    public void onCreate() {
        super.onCreate();
        if (commandParser == null) {
            LanguageManager languageManager = new LanguageManager(this);
            SpeechRecognizer recognizer = SpeechProviderManager.selectRecognitionProvider(this, languageManager);
            commandParser = new CommandParser(new ContactRepository(this), recognizer);
        }
        if (contactRepository == null) {
            contactRepository = new ContactRepository(this);
        }
        if (speechRecognizer == null) {
            LanguageManager languageManager = new LanguageManager(this);
            speechRecognizer = SpeechProviderManager.selectRecognitionProvider(this, languageManager);
        }
        if (speechListener == null) {
            speechListener = new SpeechResultListener() {
                @Override public void onResult(String s) {}
                @Override public void onError(String e) {}
            };
        }
        context = this;
    }
    private SpeechConfiguration getConfig() {
        return SpeechConfiguration.getInstance(context);
    }
    @Override
    public void onDestroy() {
        super.onDestroy();
        if (currentFSM != null) {
            currentFSM.cancel();
            currentFSM = null;
        }
    }
    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (currentFSM == null) return;
        // Route events to the FSM based on current state.
        // This is a simplified stub; real routing inspects node properties.
        if (currentFSM.getState() == WhatsAppNavigationFSM.NavigationState.OPENING_WHATSAPP
                || currentFSM.getState() == WhatsAppNavigationFSM.NavigationState.WAITING_WHATSAPP) {
            if (event.getPackageName() != null && getConfig().getWhatsAppPackageName().equals(event.getPackageName().toString())) {
                currentFSM.onWhatsAppLoaded();
            }
        }
        if (currentFSM.getState() == WhatsAppNavigationFSM.NavigationState.SEARCHING) {
            // Wait for search results to be injected by tests or higher layer.
        }
        if (currentFSM.getState() == WhatsAppNavigationFSM.NavigationState.ENTERING_NAME) {
            // Wait for search results after text entry.
        }
        if (currentFSM.getState() == WhatsAppNavigationFSM.NavigationState.IDENTIFYING
                || currentFSM.getState() == WhatsAppNavigationFSM.NavigationState.OPENING_CHAT) {
            // Search results are expected via onSearchResultsReceived.
        }
        if (currentFSM.getState() == WhatsAppNavigationFSM.NavigationState.VERIFYING) {
            // Wait for verification callback.
        }
    }
    @Override
    public void onInterrupt() {
        Log.d(TAG, "Accessibility service interrupted");
        if (currentFSM != null) {
            currentFSM.cancel();
        }
    }
    public void handleVoiceInput(String rawInput) {
        InterpretedCommand cmd = commandParser.parse(rawInput);
        if (cmd.getAction() == CommandType.CANCEL) {
            if (currentFSM != null) currentFSM.cancel();
            speechListener.onResult(context.getString(R.string.str_cancelled));
            return;
        }
        ResolutionResult res = new ContactResolver().resolve(cmd, contactRepository);
        if (res.needsClarification()) {
            speechListener.onError(res.getStatusMessage());
            return;
        }
        if (res.needsTeach()) {
            speechListener.onError(res.getStatusMessage() + " " + context.getString(R.string.str_teach_another_name));
            return;
        }
        if (res.needsUserSelection()) {
            speechListener.onError(res.getStatusMessage() + " " + context.getString(R.string.str_select_contact));
            return;
        }
        List<Contact> matches = res.getMatches();
        if (matches.isEmpty()) {
            speechListener.onError(context.getString(R.string.str_unknown_command));
            return;
        }
        currentFSM = new WhatsAppNavigationFSM(
                new WhatsAppNavigator(this, context),
                matches.get(0),
                new Handler(),
                context
        );
        currentFSM.start();
        speechListener.onResult(context.getString(R.string.str_search_started));
    }
    public void injectSearchResults(List<in.saath.voice.search.SearchResultNode> nodes) {
        if (currentFSM != null) {
            currentFSM.onSearchResultsReceived(nodes);
        }
    }
    public void injectChatOpened() {
        if (currentFSM != null) {
            currentFSM.onChatOpened();
        }
    }
    public void injectVerificationComplete(boolean success) {
        if (currentFSM != null) {
            currentFSM.onVerificationComplete(success);
        }
    }
}
