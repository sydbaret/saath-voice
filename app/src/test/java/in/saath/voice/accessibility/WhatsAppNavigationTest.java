package in.saath.voice.accessibility;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.Context;
import android.app.KeyguardManager;
import android.os.PowerManager;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Looper;
import android.view.accessibility.AccessibilityNodeInfo;
import androidx.test.core.app.ApplicationProvider;
import in.saath.voice.config.SpeechConfiguration;
import in.saath.voice.domain.Contact;
import in.saath.voice.domain.interaction.ConfirmedNavigation;
import in.saath.voice.domain.command.CommandType;
import in.saath.voice.domain.interaction.NavigationResult;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import kotlin.Unit;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static android.view.accessibility.AccessibilityNodeInfo.*;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * Sanitized v1 screen fixtures. No live WhatsApp interaction. These represent screen shapes only,
 * not a claim of compatibility with a particular third-party release.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class WhatsAppNavigationTest {
    private static final String PACKAGE = "com.whatsapp";
    private final AccessibilityService service = mock(AccessibilityService.class);
    private final List<NavigationResult> results = new ArrayList<>();
    private WhatsAppNavigation navigation;
    private final KeyguardManager keyguard = mock(KeyguardManager.class);
    private final PowerManager power = mock(PowerManager.class);
    private final SpeechConfiguration config = new SpeechConfiguration(ApplicationProvider.getApplicationContext());

    @Before
    public void setUp() {
        PackageManager packages = mock(PackageManager.class);
        when(service.getPackageManager()).thenReturn(packages);
        when(service.getSystemService(Context.KEYGUARD_SERVICE)).thenReturn(keyguard);
        when(service.getSystemService(Context.POWER_SERVICE)).thenReturn(power);
        when(power.isInteractive()).thenReturn(true);
        when(packages.getLaunchIntentForPackage(PACKAGE)).thenReturn(new Intent().setPackage(PACKAGE));
        navigation = new WhatsAppNavigation(config);
    }

    private AccessibilityNodeInfo node(String id) {
        AccessibilityNodeInfo node = mock(AccessibilityNodeInfo.class);
        when(node.getPackageName()).thenReturn(PACKAGE);
        when(node.getViewIdResourceName()).thenReturn(PACKAGE + ":id/" + id);
        when(node.isEnabled()).thenReturn(true);
        when(node.isVisibleToUser()).thenReturn(true);
        when(node.isClickable()).thenReturn(true);

        return node;
    }

    private void show(AccessibilityNodeInfo... nodes) {
        AccessibilityNodeInfo root = node("root");
        for (AccessibilityNodeInfo child : nodes) {
            when(root.findAccessibilityNodeInfosByViewId(child.getViewIdResourceName())).thenReturn(List.of(child));
        }
        when(service.getRootInActiveWindow()).thenReturn(root);
        navigation.onScreenChanged(service);
        shadowOf(Looper.getMainLooper()).idleFor(350, TimeUnit.MILLISECONDS);
    }

    private Runnable request() {
        return navigation.navigate(new ConfirmedNavigation(CommandType.VIDEO_CALL, new Contact("Rishu"), () -> true), result -> {
            results.add(result);
            return Unit.INSTANCE;
        });
    }

    private ConfirmedNavigation linked() {
        return new ConfirmedNavigation(CommandType.VIDEO_CALL,
            new Contact("Synthetic", "", "", "", "local-id", "", List.of(), "", false, "+12025550123"),
            () -> true);
    }

    @Test
    public void onlyOnePackageScopedChatIntentCanConsumeEachApproval() {
        navigation = new WhatsAppNavigation(config, service);
        ConfirmedNavigation link = linked();
        for (int i = 0; i < 2; i++) navigation.navigate(link, outcome -> {
            results.add(outcome);
            return Unit.INSTANCE;
        });
        var intent = org.mockito.ArgumentCaptor.forClass(Intent.class);
        verify(service, times(1)).startActivity(intent.capture());
        assertEquals(Intent.ACTION_VIEW, intent.getValue().getAction());
        assertEquals("https://wa.me/12025550123", intent.getValue().getDataString());
        assertEquals(PACKAGE, intent.getValue().getPackage());
        assertNull(intent.getValue().getExtras());
        assertEquals(NavigationResult.LINK_SENT, results.get(0));
        assertFalse(results.get(1).getSuccess());
        verify(service, never()).getRootInActiveWindow();
    }

    @Test
    public void untypedInvalidRevokedLockedAndCancelledRequestsHaveNoLaunch() {
        navigation.attach(service);
        var valid = linked().getContact();
        boolean[] current = {true};
        when(power.isInteractive()).thenAnswer(call -> {
            current[0] = false; // Revoked between the first check and the intent.
            return true;
        });
        for (var item : List.of(
                new ConfirmedNavigation(CommandType.CALL, valid, () -> true),
                new ConfirmedNavigation(CommandType.CANCEL, valid, () -> true),
                new ConfirmedNavigation(CommandType.UNKNOWN, valid, () -> true),
                new ConfirmedNavigation(CommandType.OPEN_CHAT, valid, () -> false),
                new ConfirmedNavigation(CommandType.OPEN_CHAT, valid, () -> current[0]))) {
            navigation.navigate(item, outcome -> { results.add(outcome); return Unit.INSTANCE; });
        }
        for (String invalid : List.of("", "12025550123", "+12025550123?text=x", "+1202", "+1 2025550123")) {
            var contact = new Contact("Synthetic", "", "", "", "id", "", List.of(), "", false, invalid);
            navigation.navigate(new ConfirmedNavigation(CommandType.VOICE_CALL, contact, () -> true),
                outcome -> { results.add(outcome); return Unit.INSTANCE; });
        }
        when(keyguard.isDeviceLocked()).thenReturn(true);
        navigation.navigate(linked(), outcome -> { results.add(outcome); return Unit.INSTANCE; });
        assertEquals(11, results.size());
        assertTrue(results.stream().noneMatch(NavigationResult::getSuccess));
        verify(service, never()).startActivity(any());
        verify(service, never()).getRootInActiveWindow();
    }

    @Test
    public void chatLinkFailureNeverFallsBackToBrowserOrAnotherLaunch() {
        navigation.attach(service);
        doThrow(new android.content.ActivityNotFoundException()).when(service).startActivity(any());
        navigation.navigate(linked(), outcome -> { results.add(outcome); return Unit.INSTANCE; });
        verify(service).startActivity(any());
        verify(service.getPackageManager(), never()).getLaunchIntentForPackage(anyString());
        assertEquals(List.of(NavigationResult.UNAVAILABLE), results);
    }

    @Test
    public void existingChatNumberIsReadOnlyAndANameGroupOrWrongNumberCannotProveIdentity() {
        navigation.attach(service);
        var title = node("conversation_contact_name");
        when(title.getText()).thenReturn("Synthetic");
        var entry = node("entry");
        when(entry.isEditable()).thenReturn(true);
        var number = node("conversation_contact_number");
        var button = node("video_call");
        var group = node("group_participants");
        var dialog = node("button1");
        for (int i = 0; i < 6; i++) {
            navigation.navigate(linked(), outcome -> { results.add(outcome); return Unit.INSTANCE; });
            when(number.getText()).thenReturn(i == 0 ? "+12025550124" : "+12025550123");
            if (i == 1) show(title, entry, button);
            else if (i == 2 || i == 3) {
                when(group.isVisibleToUser()).thenReturn(i == 2);
                show(title, entry, button, number, group);
            } else if (i == 4) show(title, entry, button, number, dialog);
            else {
                show(title, entry, button, number);
                shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS);
            }
            assertEquals(i + 1, results.size());
            assertEquals(i == 5 ? NavigationResult.NUMBER_VISIBLE : NavigationResult.CHANGED, results.get(i));
        }
        for (var item : List.of(title, entry, number, button, group, dialog)) {
            verify(item, never()).performAction(anyInt());
            verify(item, never()).performAction(anyInt(), any());
        }
        verify(service, times(6)).startActivity(any());
    }

    @Test
    public void platformAndDisabledDialogControlsOverrideAStaleMatchingConversation() {
        navigation.attach(service);
        var title = node("conversation_contact_name");
        when(title.getText()).thenReturn("Synthetic");
        var entry = node("entry");
        when(entry.isEditable()).thenReturn(true);
        var number = node("conversation_contact_number");
        when(number.getText()).thenReturn("+12025550123");
        for (String id : List.of("android:id/button1", "android:id/button2", PACKAGE + ":id/button1")) {
            var dialog = node("button1");
            when(dialog.getViewIdResourceName()).thenReturn(id);
            when(dialog.isEnabled()).thenReturn(id.startsWith("android"));
            navigation.navigate(linked(), outcome -> { results.add(outcome); return Unit.INSTANCE; });
            show(title, entry, number, dialog);
            shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS);
            verify(dialog, never()).performAction(anyInt());
        }
        assertEquals(List.of(NavigationResult.CHANGED, NavigationResult.CHANGED,
                NavigationResult.CHANGED), results);
    }

    @Test
    public void disabledOrInterruptedService_completesAndDoesNotResume() {
        request();
        assertEquals(List.of(NavigationResult.SERVICE_DISABLED), results);
        verify(service, never()).startActivity(any());
        navigation.attach(service);
        request();
        navigation.detach(service);
        navigation.attach(service);
        AccessibilityNodeInfo fab = node("fab");
        when(fab.getContentDescription()).thenReturn("New chat");
        show(fab);
        verify(fab, never()).performAction(ACTION_CLICK);
        assertEquals(List.of(NavigationResult.SERVICE_DISABLED, NavigationResult.CANCELLED), results);
    }

    @Test
    public void visibleLabelsAndMatchingTitlesOnlyOfferGuidanceAndNeverTypeSelectOrDial() {
        navigation.attach(service);
        Runnable cancel = request();
        AccessibilityNodeInfo fab = node("fab");
        when(fab.getContentDescription()).thenReturn("New chat");
        show(fab);
        verify(fab, never()).performAction(ACTION_CLICK);
        shadowOf(Looper.getMainLooper()).idleFor(200, TimeUnit.MILLISECONDS);
        assertEquals(List.of(NavigationResult.CHAT_LIST), results);
        request();

        AccessibilityNodeInfo list = node("contactpicker_list");
        AccessibilityNodeInfo menu = node("menuitem_search");
        show(list, menu);
        verify(menu, never()).performAction(ACTION_CLICK);
        request();

        AccessibilityNodeInfo query = node("search_src_text");
        when(query.isEditable()).thenReturn(true);
        show(list, query);
        verify(query, never()).performAction(eq(ACTION_SET_TEXT), any(Bundle.class));

        request();
        when(query.getText()).thenReturn("Rishu");
        AccessibilityNodeInfo name = node("contactpicker_row_name");
        when(name.getText()).thenReturn("Rishu");
        show(list, query, name);
        verify(name, never()).performAction(ACTION_CLICK);
        verify(query, never()).performAction(anyInt(), any());
        request();

        AccessibilityNodeInfo title = node("conversation_contact_name");
        when(title.getText()).thenReturn("Rishu");
        AccessibilityNodeInfo entry = node("entry");
        when(entry.isEditable()).thenReturn(true);
        AccessibilityNodeInfo voice = node("voice_call");
        AccessibilityNodeInfo video = node("video_call");
        show(title, entry, voice, video);
        show(title, entry, voice, video);
        cancel.run();
        verify(video, never()).performAction(ACTION_CLICK);
        verify(voice, never()).performAction(ACTION_CLICK);
        verify(entry, never()).performAction(anyInt(), any());
        assertEquals(List.of(NavigationResult.CHAT_LIST, NavigationResult.CHANGED, NavigationResult.CHANGED,
                NavigationResult.CHANGED, NavigationResult.CHANGED), results);
    }

    @Test
    public void switchingAwayWhileWaitingForPicker_cancelsWithoutReadingOtherApps() {
        navigation.attach(service);
        request();
        AccessibilityNodeInfo fab = node("fab");
        when(fab.getContentDescription()).thenReturn("New chat");
        show(fab);
        AccessibilityNodeInfo other = mock(AccessibilityNodeInfo.class);
        when(other.getPackageName()).thenReturn("com.example.other");
        when(service.getRootInActiveWindow()).thenReturn(other);
        shadowOf(Looper.getMainLooper()).idleFor(600, TimeUnit.MILLISECONDS);
        verify(other).getPackageName();
        verifyNoMoreInteractions(other);
        AccessibilityNodeInfo menu = node("menuitem_search");
        show(node("contactpicker_list"), menu);
        verify(menu, never()).performAction(ACTION_CLICK);
        assertEquals(List.of(NavigationResult.CHANGED), results);
    }

    @Test
    public void staleQueryOrUnrelatedButton_cannotTriggerAction() {
        navigation.attach(service);
        request();
        AccessibilityNodeInfo fab = node("fab");
        when(fab.getContentDescription()).thenReturn("New call");
        show(fab);
        verify(fab, never()).performAction(ACTION_CLICK);

        request();
        AccessibilityNodeInfo query = node("search_src_text");
        when(query.isEditable()).thenReturn(true);
        when(query.getText()).thenReturn("Different person");
        show(node("contactpicker_list"), query);
        verify(query, never()).performAction(anyInt(), any());
        assertEquals(List.of(NavigationResult.CHANGED, NavigationResult.CHANGED), results);
    }

    @Test
    public void optionalServiceIsNotRequiredForNormalLaunchAndTheIntentHasNoRecipient() {
        navigation = new WhatsAppNavigation(config, service);
        Runnable cancel = request();
        cancel.run();
        var intent = org.mockito.ArgumentCaptor.forClass(Intent.class);
        verify(service).startActivity(intent.capture());
        assertEquals(PACKAGE, intent.getValue().getPackage());
        assertNull(intent.getValue().getData());
        assertNull(intent.getValue().getExtras());
        assertEquals(List.of(NavigationResult.HANDOFF), results);
        verify(service, never()).getRootInActiveWindow();
    }

    @Test
    public void lockedDisplayAndTurnedOffScreenRejectLaunch() {
        navigation.attach(service);
        when(keyguard.isDeviceLocked()).thenReturn(true);
        request();
        when(keyguard.isDeviceLocked()).thenReturn(false);
        when(power.isInteractive()).thenReturn(false);
        request();
        verify(service, never()).startActivity(any());
        assertEquals(List.of(NavigationResult.LOCKED, NavigationResult.LOCKED), results);
    }

    @Test
    public void interruptDepartureBeforeFirstSampleAndStaleCancelDoNotResume() {
        navigation.attach(service);
        Runnable stale = request();
        navigation.interrupt(service);
        request();
        stale.run();
        AccessibilityNodeInfo other = mock(AccessibilityNodeInfo.class);
        when(other.getPackageName()).thenReturn("com.example.other");
        when(service.getRootInActiveWindow()).thenReturn(other);
        shadowOf(Looper.getMainLooper()).idleFor(250, TimeUnit.MILLISECONDS);
        verify(other).getPackageName();
        verifyNoMoreInteractions(other);
        AccessibilityNodeInfo picker = node("contactpicker_list");
        show(picker);
        verify(picker, never()).performAction(anyInt());
        assertEquals(List.of(NavigationResult.CANCELLED, NavigationResult.CHANGED), results);
    }

    @Test
    public void rapidEventsCannotStarveLocalizedGuidanceOrTriggerATap() {
        navigation.attach(service);
        for (String label : List.of("New chat", "नई चैट", "নতুন চ্যাট")) {
            request();
            var fab = node("fab");
            var root = node("root");
            when(fab.getContentDescription()).thenReturn(label);
            when(root.findAccessibilityNodeInfosByViewId(fab.getViewIdResourceName())).thenReturn(List.of(fab));
            when(service.getRootInActiveWindow()).thenReturn(root);
            for (int i = 0; i < 10; i++) {
                navigation.onScreenChanged(service);
                shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS);
            }
            verify(fab, never()).performAction(anyInt());
        }
        assertEquals(List.of(NavigationResult.CHAT_LIST, NavigationResult.CHAT_LIST, NavigationResult.CHAT_LIST), results);
    }

    @Test
    public void loadingSettledEmptyAndUnsupportedHaveDistinctOutcomes() {
        navigation.attach(service);
        request();
        var list = node("contactpicker_list");
        show(list, node("progress_bar"));
        assertTrue(results.isEmpty());
        show(list, node("no_results"));
        shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS);
        assertEquals(List.of(NavigationResult.NO_MATCH), results);
        request();
        show(node("unknown"));
        shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS);
        assertEquals(List.of(NavigationResult.NO_MATCH, NavigationResult.UNSUPPORTED), results);
    }

    @Test
    public void sameTitleHiddenGroupAndRecycledRowRemainReadOnly() {
        navigation.attach(service);
        request();
        var name = node("contactpicker_row_name");
        var parent = node("contactpicker_row");
        when(name.isClickable()).thenReturn(false);
        when(name.getText()).thenReturn("Rishu");
        when(name.getParent()).thenReturn(parent);
        var hidden = node("group_participants");
        when(hidden.isVisibleToUser()).thenReturn(false);
        show(node("contactpicker_list"), name, hidden);
        when(name.getText()).thenReturn("Someone Else");
        verify(name, never()).performAction(anyInt());
        verify(parent, never()).performAction(anyInt());
        request();
        var title = node("conversation_contact_name");
        when(title.getText()).thenReturn("Rishu");
        var button = node("video_call");
        show(title, node("entry"), hidden, button);
        verify(button, never()).performAction(anyInt());
        assertEquals(List.of(NavigationResult.CHANGED, NavigationResult.CHANGED), results);
    }

    @Test
    public void elapsedDeadlineWinsBeforeHandlerPollAndPreventsAnyTreeRead() {
        long[] elapsed = {0};
        navigation = new WhatsAppNavigation(config, service, () -> elapsed[0]);
        navigation.attach(service);
        request();
        elapsed[0] = 30_001;
        shadowOf(Looper.getMainLooper()).idleFor(250, TimeUnit.MILLISECONDS);
        verify(service, never()).getRootInActiveWindow();
        assertEquals(List.of(NavigationResult.TIMEOUT), results);
    }
}
