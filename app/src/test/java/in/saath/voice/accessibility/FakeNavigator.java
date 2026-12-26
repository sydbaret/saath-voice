package in.saath.voice.accessibility;
import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import in.saath.voice.accessibility.WhatsAppNavigator;
import java.util.ArrayList;
import java.util.List;
import in.saath.voice.search.WhatsAppSearchResult;
public class FakeNavigator extends WhatsAppNavigator {
    public List<String> openedApps = new ArrayList<>();
    public List<String> searchedTexts = new ArrayList<>();
    public List<in.saath.voice.search.WhatsAppSearchResult> openedChats = new ArrayList<>();
    public boolean verified = false;
    public FakeNavigator(Object service, Object context) {
        super((AccessibilityService) service, (Context) context);
    }
    @Override
    public void openApp(String packageName) {
        openedApps.add(packageName);
    }
    @Override
    public void findSearchControl() {
        // no-op
    }
    @Override
    public void enterSearchText(String text) {
        searchedTexts.add(text);
    }
    @Override
    public void openChatForResult(WhatsAppSearchResult result) {
        openedChats.add(result);
    }
    @Override
    public void verifyConversation() {
        verified = true;
    }
}
