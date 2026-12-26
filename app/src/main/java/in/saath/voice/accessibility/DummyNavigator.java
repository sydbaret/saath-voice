package in.saath.voice.accessibility;
import android.accessibilityservice.AccessibilityService;
import android.content.Context;
public class DummyNavigator extends WhatsAppNavigator {
    public DummyNavigator(Context context) {
        super(null, context);
    }
    @Override public void openApp(String packageName) {}
    @Override public void findSearchControl() {}
    @Override public void enterSearchText(String text) {}
    @Override public void openChatForResult(in.saath.voice.search.WhatsAppSearchResult result) {}
    @Override public void verifyConversation() {}
    @Override public void stopSafely() {
        super.stopSafely();
    }
}
