package in.saath.voice.accessibility;
import android.os.Handler;
import android.content.Context;
import in.saath.voice.domain.Contact;
import in.saath.voice.domain.command.CommandType;
import in.saath.voice.domain.interaction.NavigationResult;
import in.saath.voice.domain.search.SearchResultNode;
import in.saath.voice.search.SyntheticNode;
import android.os.Looper;
import java.util.concurrent.TimeUnit;
import kotlin.Unit;
import static org.robolectric.Shadows.shadowOf;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import androidx.test.core.app.ApplicationProvider;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;


@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "hi")
public class WhatsAppNavigationFSMTest {
    private final List<NavigationResult> finished = new ArrayList<>();

    private WhatsAppNavigationFSM request(FakeNavigator navigator, Contact contact, CommandType action) {
        return new WhatsAppNavigationFSM(navigator, contact.getExactName(), action,
            new Handler(Looper.getMainLooper()), 500, result -> {
                finished.add(result);
                return Unit.INSTANCE;
            });
    }

    private String feedback(WhatsAppNavigationFSM fsm) {
        Context context = ApplicationProvider.getApplicationContext();
        return context.getString(in.saath.voice.adapter.NavigationMessagesKt.getMessage(fsm.getResult()));
    }

    @Test
    public void successfulNavigation_completesWithCorrectFeedback() {
        Contact contact = new Contact("Rishu", "Rishu", "", "");
        FakeNavigator navigator = new FakeNavigator();
        WhatsAppNavigationFSM fsm = request(navigator, contact, CommandType.OPEN_CHAT);
        fsm.start();
        assertEquals(WhatsAppNavigationFSM.NavigationState.OPENING_WHATSAPP, fsm.getState());
        fsm.onWhatsAppLoaded();
        fsm.onSearchControlFound();
        List<SearchResultNode> results = List.of(
            new SyntheticNode("android.widget.TextView", "Rishu", "", "", "com.whatsapp", true, false).verifiedIdentity()
        );
        fsm.onSearchResultsReceived(results);
        fsm.onChatOpened();
        assertTrue(navigator.verified);
        assertTrue(navigator.videoCalls.isEmpty());
        assertEquals(WhatsAppNavigationFSM.NavigationState.COMPLETED, fsm.getState());
        assertTrue(navigator.openedApps.contains("com.whatsapp"));
        assertEquals("Rishu", navigator.searchedTexts.get(0));
        assertEquals(1, navigator.openedChats.size());
        assertTrue(feedback(fsm).contains("सफलतापूर्वक"));
    }
    @Test
    public void wrongContactName_stopsAtManualSelection() {
        Contact contact = new Contact("Amit", "Amit", "", "");
        FakeNavigator navigator = new FakeNavigator();
        WhatsAppNavigationFSM fsm = request(navigator, contact, CommandType.OPEN_CHAT);
        fsm.start();
        fsm.onWhatsAppLoaded();
        fsm.onSearchControlFound();
        List<SearchResultNode> results = List.of(
            new SyntheticNode("android.widget.TextView", "Rishu", "", "", "com.whatsapp", true, false).verifiedIdentity()
        );
        fsm.onSearchResultsReceived(results);
        assertEquals(WhatsAppNavigationFSM.NavigationState.MANUAL_SELECTION, fsm.getState());
        assertTrue(feedback(fsm).contains("मिलान नहीं मिला"));
    }
    @Test
    public void duplicateNames_stopsAtManualSelection() {
        Contact contact = new Contact("Rishu", "Rishu", "", "");
        FakeNavigator navigator = new FakeNavigator();
        WhatsAppNavigationFSM fsm = request(navigator, contact, CommandType.OPEN_CHAT);
        fsm.start();
        fsm.onWhatsAppLoaded();
        fsm.onSearchControlFound();
        List<SearchResultNode> results = List.of(
            new SyntheticNode("android.widget.TextView", "Rishu", "", "", "com.whatsapp", true, false).verifiedIdentity(),
            new SyntheticNode("android.widget.TextView", "Rishu", "", "", "com.whatsapp", true, false).verifiedIdentity()
        );
        fsm.onSearchResultsReceived(results);
        assertEquals(WhatsAppNavigationFSM.NavigationState.MANUAL_SELECTION, fsm.getState());
        assertTrue(feedback(fsm).contains("पहचान निश्चित नहीं"));
    }
    @Test
    public void cancelDuringOpening_setsCancelledAndDoesNotResume() {
        Contact contact = new Contact("Rishu", "Rishu", "", "");
        FakeNavigator navigator = new FakeNavigator();
        WhatsAppNavigationFSM fsm = request(navigator, contact, CommandType.OPEN_CHAT);
        fsm.start();
        fsm.cancel();
        assertEquals(WhatsAppNavigationFSM.NavigationState.CANCELLED, fsm.getState());
        assertTrue(fsm.isCancelled());
        fsm.start();
        assertEquals(WhatsAppNavigationFSM.NavigationState.CANCELLED, fsm.getState());
        // Cannot resume automatically because start() checks IDLE.
    }
    @Test
    public void timeoutDuringOpening_setsCancelled() {
        Contact contact = new Contact("Rishu", "Rishu", "", "");
        FakeNavigator navigator = new FakeNavigator();
        WhatsAppNavigationFSM fsm = request(navigator, contact, CommandType.OPEN_CHAT);
        fsm.start();
        shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS);
        assertTrue(fsm.isCancelled());
        assertEquals(List.of(NavigationResult.TIMEOUT), finished);
        assertEquals(WhatsAppNavigationFSM.NavigationState.CANCELLED, fsm.getState());
    }
    @Test
    public void appSwitching_timeoutCancelsNavigation() {
        Contact contact = new Contact("Rishu", "Rishu", "", "");
        FakeNavigator navigator = new FakeNavigator();
        WhatsAppNavigationFSM fsm = request(navigator, contact, CommandType.OPEN_CHAT);
        fsm.start();
        shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS);
        fsm.onWhatsAppLoaded();
        fsm.onSearchControlFound();
        assertTrue(navigator.searchedTexts.isEmpty());
        assertEquals(WhatsAppNavigationFSM.NavigationState.CANCELLED, fsm.getState());
    }
    @Test
    public void cancelledRequestCannotResumeAutomatically() {
        Contact contact = new Contact("Rishu", "Rishu", "", "");
        FakeNavigator navigator = new FakeNavigator();
        WhatsAppNavigationFSM fsm = request(navigator, contact, CommandType.OPEN_CHAT);
        fsm.start();
        fsm.cancel();
        assertFalse(fsm.getState() == WhatsAppNavigationFSM.NavigationState.IDLE);
        fsm.start();
        assertEquals(WhatsAppNavigationFSM.NavigationState.CANCELLED, fsm.getState());
    }

    private WhatsAppNavigationFSM videoRequest(FakeNavigator navigator) {
        Contact contact = new Contact("Rishu", "Rishu", "", "");
        WhatsAppNavigationFSM fsm = request(navigator, contact, CommandType.VIDEO_CALL);
        fsm.start();
        fsm.onWhatsAppLoaded();
        fsm.onSearchControlFound();
        fsm.onSearchResultsReceived(List.of(
            new SyntheticNode("android.widget.TextView", "Rishu", "", "", "com.whatsapp", true, false).verifiedIdentity()
        ));
        assertTrue(navigator.videoCalls.isEmpty());
        return fsm;
    }

    @Test
    public void verifiedChat_requestsVideoCallOnlyOnce() {
        FakeNavigator navigator = new FakeNavigator();
        WhatsAppNavigationFSM fsm = videoRequest(navigator);
        fsm.onChatOpened();
        fsm.onChatOpened();
        fsm.cancel();
        shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS);
        assertEquals(List.of(true), navigator.videoCalls);
        assertEquals(List.of(NavigationResult.CALL_REQUESTED), finished);
    }

    @Test
    public void changedConversation_cannotPlaceACall() {
        FakeNavigator navigator = new FakeNavigator();
        WhatsAppNavigationFSM fsm = videoRequest(navigator);
        navigator.titleMatches = false;
        fsm.onChatOpened();
        assertTrue(navigator.videoCalls.isEmpty());
        assertEquals(List.of(NavigationResult.CHANGED), finished);
    }

    @Test
    public void changedAfterVerification_cannotPlaceACall() {
        FakeNavigator navigator = new FakeNavigator();
        WhatsAppNavigationFSM fsm = videoRequest(navigator);
        navigator.stillMatches = false;
        fsm.onChatOpened();
        assertTrue(navigator.videoCalls.isEmpty());
        assertEquals(List.of(NavigationResult.CHANGED), finished);
    }

    @Test
    public void noOutOfOrderEventsOrOtherApps() {
        FakeNavigator navigator = new FakeNavigator();
        WhatsAppNavigationFSM fsm = request(navigator, new Contact("Rishu", "", "", ""), CommandType.VOICE_CALL);
        fsm.start();
        fsm.onChatOpened();
        assertFalse(navigator.verified);
        fsm.onWhatsAppLoaded();
        fsm.onSearchControlFound();
        fsm.onSearchResultsReceived(List.of(
            new SyntheticNode("android.widget.TextView", "Rishu", "WhatsApp", "", "other.package", true, false)
        ));
        assertTrue(navigator.openedChats.isEmpty());
        assertTrue(navigator.videoCalls.isEmpty());
        assertEquals(List.of(NavigationResult.AMBIGUOUS), finished);
    }

    @Test
    public void unverifiedSameNameAndEmptySearchStopBeforeOpeningAChat() {
        FakeNavigator navigator = new FakeNavigator();
        for (boolean empty : List.of(false, true)) {
            WhatsAppNavigationFSM fsm = request(navigator, new Contact("Maya"), CommandType.VOICE_CALL);
            fsm.start();
            fsm.onWhatsAppLoaded();
            fsm.onSearchControlFound();
            fsm.onSearchResultsReceived(empty ? List.of() : List.of(new SyntheticNode(
                "android.widget.TextView", "Maya", "", "com.whatsapp:id/contactpicker_row_name",
                "com.whatsapp", true, false)));
            fsm.onChatOpened();
        }
        assertEquals(List.of(NavigationResult.AMBIGUOUS, NavigationResult.NO_MATCH), finished);
        assertTrue(navigator.openedChats.isEmpty());
        assertTrue(navigator.videoCalls.isEmpty());
    }

    @Test
    public void expiredVerifiedDriverCannotTypeOrDialEvenBeforeHandlerWakes() {
        long[] time = {0};
        FakeNavigator navigator = new FakeNavigator();
        for (boolean expireBeforeTyping : List.of(true, false)) {
            WhatsAppNavigationFSM fsm = new WhatsAppNavigationFSM(navigator, "Maya", CommandType.VOICE_CALL,
                new Handler(Looper.getMainLooper()), 500, () -> time[0], outcome -> {
                    finished.add(outcome);
                    return Unit.INSTANCE;
                });
            fsm.start();
            fsm.onWhatsAppLoaded();
            if (expireBeforeTyping) time[0] += 501;
            fsm.onSearchControlFound();
            fsm.onSearchResultsReceived(List.of(new SyntheticNode(
                "android.widget.TextView", "Maya", "", "", "com.whatsapp", true, false).verifiedIdentity()));
            time[0] += 501;
            fsm.onChatOpened();
        }
        assertEquals(List.of(NavigationResult.TIMEOUT, NavigationResult.TIMEOUT), finished);
        assertEquals(List.of("Maya"), navigator.searchedTexts);
        assertEquals(1, navigator.openedChats.size());
        assertTrue(navigator.videoCalls.isEmpty());
    }
}
