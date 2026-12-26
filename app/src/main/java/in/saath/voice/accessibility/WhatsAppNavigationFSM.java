package in.saath.voice.accessibility;
import in.saath.voice.contact.Contact;
import in.saath.voice.search.SearchResultClassification;
import in.saath.voice.search.SearchResultNode;
import in.saath.voice.search.WhatsAppSearchResult;
import in.saath.voice.search.WhatsAppSearchResultClassifier;
import in.saath.voice.search.SearchResultType;
import in.saath.voice.config.SpeechConfiguration;
import in.saath.voice.diagnostics.DevelopmentDiagnostics;
import java.util.List;
import java.util.ArrayList;
import android.os.Handler;
import android.content.Context;
import in.saath.voice.R;
public class WhatsAppNavigationFSM {
    public enum NavigationState {
        IDLE, OPENING_WHATSAPP, WAITING_WHATSAPP, SEARCHING, ENTERING_NAME,
        WAITING_RESULTS, IDENTIFYING, OPENING_CHAT, VERIFYING,
        COMPLETED, CANCELLED, MANUAL_SELECTION
    }
    private NavigationState state = NavigationState.IDLE;
    private final WhatsAppNavigator navigator;
    private final Contact targetContact;
    private final Handler handler;
    private final Runnable timeoutTask;
    private volatile boolean cancelled = false;
    private String feedback = "";
    private final Context context;
    private long timeoutMs;
    public WhatsAppNavigationFSM(WhatsAppNavigator navigator, Contact targetContact, Handler handler, Context context) {
        this.navigator = navigator;
        this.targetContact = targetContact;
        this.handler = handler;
        this.timeoutTask = this::onTimeout;
        this.context = context;
        this.timeoutMs = SpeechConfiguration.getInstance(context).getWhatsAppTimeoutMs();
    }
    private SpeechConfiguration getConfig() {
        return SpeechConfiguration.getInstance(context);
    }
    public void start() {
        if (state != NavigationState.IDLE) return;
        state = NavigationState.OPENING_WHATSAPP;
        try {
            feedback = context.getString(R.string.str_whatsapp_opening);
        } catch (Exception e) {
            feedback = "WhatsApp खोल रहे हैं...";
        }
        navigator.openApp(getConfig().getWhatsAppPackageName());
        if (handler != null) { handler.postDelayed(timeoutTask, timeoutMs); }
    }
    public void cancel() {
        cancelled = true;
        state = NavigationState.CANCELLED;
        if (handler != null) { handler.removeCallbacks(timeoutTask); }
        feedback = "रद्द किया गया।";
    }
    public void onWhatsAppLoaded() {
        if (cancelled) return;
        state = NavigationState.SEARCHING;
        feedback = "खोज शुरू कर रहे हैं...";
        navigator.findSearchControl();
    }
    public void onSearchControlFound() {
        if (cancelled) return;
        state = NavigationState.ENTERING_NAME;
        feedback = "संपर्क नाम दर्ज कर रहे हैं...";
        navigator.enterSearchText(targetContact.getExactName());
    }
    public void onSearchResultsReceived(List<SearchResultNode> nodes) {
        if (cancelled) return;
        state = NavigationState.IDENTIFYING;
        SearchResultClassification classification = navigator.analyzeSearchResults(nodes);
        if (!classification.hasReliableContactMatch()) {
            state = NavigationState.MANUAL_SELECTION;
            feedback = "पहचान निश्चित नहीं। कृपया मैन्युअल चयन करें।";
            return;
        }
        WhatsAppSearchResult match = findMatch(classification, targetContact.getExactName());
        if (match == null) {
            state = NavigationState.MANUAL_SELECTION;
            feedback = "मिलान नहीं मिला। कृपया मैन्युअल चयन करें।";
            return;
        }
        state = NavigationState.OPENING_CHAT;
        feedback = "बातचीत खोल रहे हैं...";
        navigator.openChatForResult(match);
    }
    public void onChatOpened() {
        if (cancelled) return;
        state = NavigationState.VERIFYING;
        feedback = "सत्यापन कर रहे हैं...";
        navigator.verifyConversation();
    }
    public void onVerificationComplete(boolean success) {
        if (cancelled) return;
        if (handler != null) { handler.removeCallbacks(timeoutTask); }
        if (success) {
            state = NavigationState.COMPLETED;
            feedback = "सफलतापूर्वक खुल गया।";
        } else {
            state = NavigationState.MANUAL_SELECTION;
            feedback = "सत्यापन विफल। कृपया मैन्युअल चयन करें।";
        }
    }
    private WhatsAppSearchResult findMatch(SearchResultClassification classification, String expectedName) {
        for (WhatsAppSearchResult r : classification.getResults()) {
            if (r.getType() == SearchResultType.INDIVIDUAL_CONTACT
                    && r.getDisplayName() != null
                    && r.getDisplayName().equalsIgnoreCase(expectedName)) {
                return r;
            }
        }
        return null;
    }
    private void onTimeout() {
        if (cancelled) return;
        state = NavigationState.CANCELLED;
        feedback = "समय समाप्त। रद्द किया गया।";
    }
    public NavigationState getState() { return state; }
    public String getFeedback() { return feedback; }
    public boolean isCancelled() { return cancelled; }
}
