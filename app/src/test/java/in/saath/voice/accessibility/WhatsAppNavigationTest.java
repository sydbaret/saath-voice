package in.saath.voice.accessibility;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Looper;
import android.view.accessibility.AccessibilityNodeInfo;
import androidx.test.core.app.ApplicationProvider;
import in.saath.voice.config.SpeechConfiguration;
import in.saath.voice.domain.command.CommandType;
import in.saath.voice.domain.interaction.NavigationResult;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import kotlin.Unit;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static android.view.accessibility.AccessibilityNodeInfo.*;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;
import static org.robolectric.Shadows.shadowOf;

/** The service and nodes are doubles. The bridge, driver, classification and FSM are real. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class WhatsAppNavigationTest {
    private static final String PACKAGE = "com.whatsapp";
    private final AccessibilityService service = mock(AccessibilityService.class);
    private final List<NavigationResult> results = new ArrayList<>();
    private WhatsAppNavigation navigation;

    @Before
    public void setUp() {
        PackageManager packages = mock(PackageManager.class);
        when(service.getPackageManager()).thenReturn(packages);
        when(packages.getLaunchIntentForPackage(PACKAGE)).thenReturn(new Intent().setPackage(PACKAGE));
        navigation = new WhatsAppNavigation(new SpeechConfiguration(ApplicationProvider.getApplicationContext()));
    }

    private AccessibilityNodeInfo node(String id) {
        AccessibilityNodeInfo node = mock(AccessibilityNodeInfo.class);
        when(node.getPackageName()).thenReturn(PACKAGE);
        when(node.getViewIdResourceName()).thenReturn(PACKAGE + ":id/" + id);
        when(node.isEnabled()).thenReturn(true);
        when(node.isVisibleToUser()).thenReturn(true);
        when(node.isClickable()).thenReturn(true);
        when(node.performAction(ACTION_CLICK)).thenReturn(true);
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
        return navigation.navigate(CommandType.VIDEO_CALL, "Rishu", result -> {
            results.add(result);
            return Unit.INSTANCE;
        });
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
    public void pickerThenVerifiedChat_onlyRequestedActionIsTapped() {
        navigation.attach(service);
        Runnable cancel = request();
        AccessibilityNodeInfo fab = node("fab");
        when(fab.getContentDescription()).thenReturn("New chat");
        show(fab);
        verify(fab).performAction(ACTION_CLICK);

        AccessibilityNodeInfo list = node("contactpicker_list");
        AccessibilityNodeInfo menu = node("menuitem_search");
        show(list, menu);
        verify(menu).performAction(ACTION_CLICK);

        AccessibilityNodeInfo query = node("search_src_text");
        when(query.isEditable()).thenReturn(true);
        when(query.performAction(eq(ACTION_SET_TEXT), any(Bundle.class))).thenReturn(true);
        show(list, query);
        ArgumentCaptor<Bundle> args = ArgumentCaptor.forClass(Bundle.class);
        verify(query).performAction(eq(ACTION_SET_TEXT), args.capture());
        assertEquals("Rishu", args.getValue().getCharSequence(ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE));

        when(query.getText()).thenReturn("Rishu");
        AccessibilityNodeInfo name = node("contactpicker_row_name");
        when(name.getText()).thenReturn("Rishu");
        show(list, query, name);
        verify(name).performAction(ACTION_CLICK);
        assertTrue(results.isEmpty());

        AccessibilityNodeInfo title = node("conversation_contact_name");
        when(title.getText()).thenReturn("Rishu");
        AccessibilityNodeInfo entry = node("entry");
        when(entry.isEditable()).thenReturn(true);
        AccessibilityNodeInfo voice = node("voice_call");
        AccessibilityNodeInfo video = node("video_call");
        show(title, entry, voice, video);
        show(title, entry, voice, video);
        cancel.run();
        verify(video).performAction(ACTION_CLICK);
        verify(voice, never()).performAction(ACTION_CLICK);
        verify(entry, never()).performAction(anyInt(), any());
        assertEquals(List.of(NavigationResult.CALL_REQUESTED), results);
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
}
