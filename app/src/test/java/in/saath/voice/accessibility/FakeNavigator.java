package in.saath.voice.accessibility;

import in.saath.voice.search.WhatsAppSearchResult;
import java.util.ArrayList;
import java.util.List;

public class FakeNavigator implements NavigationDriver {
    public List<String> openedApps = new ArrayList<>();
    public List<String> searchedTexts = new ArrayList<>();
    public List<WhatsAppSearchResult> openedChats = new ArrayList<>();
    public List<Boolean> videoCalls = new ArrayList<>();
    public boolean verified;
    public boolean titleMatches = true;
    public boolean stillMatches = true;

    @Override public boolean openApp(String packageName) {
        openedApps.add(packageName);
        return true;
    }

    @Override public boolean findSearchControl() { return true; }

    @Override public boolean enterSearchText(String text) {
        searchedTexts.add(text);
        return true;
    }

    @Override public boolean openChatForResult(WhatsAppSearchResult result) {
        openedChats.add(result);
        return true;
    }

    @Override public boolean verifyConversation(String expectedName) {
        verified = true;
        return titleMatches;
    }

    @Override public boolean requestCall(String expectedName, boolean video) {
        if (!stillMatches || !verified) return false;
        videoCalls.add(video);
        return true;
    }
}
