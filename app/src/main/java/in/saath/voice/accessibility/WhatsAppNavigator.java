package in.saath.voice.accessibility;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.os.Handler;
import android.view.accessibility.AccessibilityNodeInfo;
import in.saath.voice.config.SpeechConfiguration;
import in.saath.voice.diagnostics.DevelopmentDiagnostics;
import in.saath.voice.search.SearchResultClassification;
import in.saath.voice.search.SearchResultNode;
import in.saath.voice.search.WhatsAppSearchResultClassifier;
import java.util.ArrayList;
import java.util.List;

public class WhatsAppNavigator {
    private final AccessibilityService service;
    private final Context context;
    private final Handler handler = new Handler();
    private long timeoutMs = getConfig().getWhatsAppTimeoutMs();

    private SpeechConfiguration getConfig() {
        return SpeechConfiguration.getInstance(context);
    }

    public WhatsAppNavigator(AccessibilityService service, Context context) {
        this.service = service;
        this.context = context;
    }

    public Context getContext() { return context; }

    public SearchResultClassification analyzeSearchResults(List<SearchResultNode> nodes) {
        WhatsAppSearchResultClassifier classifier = new WhatsAppSearchResultClassifier();
        return classifier.classify(nodes);
    }

    public void openApp(String packageName) {
        android.content.Intent intent = context.getPackageManager().getLaunchIntentForPackage(packageName);
        if (intent != null) {
            context.startActivity(intent);
        }
    }

    public void findSearchControl() {
        // In a real implementation, scan the accessibility tree for the search edit box.
        // For unit tests, this is a no-op that signals the FSM to proceed.
    }

    public void enterSearchText(String text) {
        // In a real implementation, locate the search edit node and type the text.
    }

    public void openChatForResult(in.saath.voice.search.WhatsAppSearchResult result) {
        // In a real implementation, locate the result node by display name and click it.
    }

    public void verifyConversation() {
        // In a real implementation, check the current screen for a chat view.
    }

    public void stopSafely() {
        handler.removeCallbacksAndMessages(null);
    }
}
