package `in`.saath.voice.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import `in`.saath.voice.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SaathUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun label(id: Int) = compose.activity.getString(id)

    private fun awaitNode(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        // During an Activity transition there can briefly be no Compose root.
        // Keep waiting for exactly one match under the same deadline.
        compose.waitUntil(10_000) {
            compose.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).size == 1
        }
        return compose.onNode(matcher)
    }

    private fun tap(id: Int) = awaitNode(hasText(label(id)) and hasClickAction()).performScrollTo().performClick()

    private fun closeSoftKeyboard() {
        val ime = WindowInsetsCompat.Type.ime()
        val decor = compose.runOnIdle {
            val monitor = ActivityLifecycleMonitorRegistry.getInstance()
            val window = monitor.getActivitiesInStage(Stage.RESUMED).single().window
            WindowCompat.getInsetsController(window, window.decorView).hide(ime)
            window.decorView
        }
        compose.waitUntil(10_000) {
            compose.runOnUiThread { ViewCompat.getRootWindowInsets(decor)?.isVisible(ime) == false }
        }
    }

    @Test
    fun optionalAccessCanBeDeclinedAndPairingNeedsBothInputs() {
        awaitNode(hasContentDescription(label(R.string.btn_settings))).performClick()
        awaitNode(hasText(label(R.string.connect_sarvam)) and hasClickAction())
            .performScrollTo().assertIsNotEnabled()
        repeat(2) {
            tap(R.string.accessibility_open)
            val layouts = mutableListOf<TextLayoutResult>()
            awaitNode(hasText(label(R.string.accessibility_disclosure))).assertExists()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertFalse("Access disclosure was truncated", layouts.single().hasVisualOverflow)
            awaitNode(hasText(label(R.string.btn_cancel)) and hasAnyAncestor(isDialog())).performClick()
            awaitNode(hasText(label(R.string.accessibility_open))).assertExists()
        }
        awaitNode(hasContentDescription(label(R.string.ui_back))).performClick()
        awaitNode(hasContentDescription(label(R.string.home_speak))).assertExists()
    }

    @Test
    fun contactSurvivesEditingAndNicknameSearch() {
        val name = "Maya " + System.nanoTime()
        // Run against an empty test install. Never operate on an existing address book.
        awaitNode(hasText(label(R.string.home_empty))).assertExists()
        tap(R.string.btn_find_contact)
        awaitNode(hasText(label(R.string.msg_no_contacts))).assertExists()
        awaitNode(hasContentDescription(label(R.string.ui_back))).performClick()
        tap(R.string.btn_add_person)
        tap(R.string.btn_save)
        awaitNode(hasText(label(R.string.err_exact_name_required))).assertExists()
        // Finish single-line input before scrolling to Save. IME insets move its tap target.
        awaitNode(hasText(label(R.string.hint_exact_name)) and hasSetTextAction()).performTextInput(name)
        awaitNode(hasText(name) and hasSetTextAction()).assertIsEnabled()
        closeSoftKeyboard()
        tap(R.string.btn_save)
        awaitNode(hasText(label(R.string.home_example))).assertExists()
        compose.onAllNodes(hasText(name, substring = true)).assertCountEquals(0)
        tap(R.string.btn_find_contact)
        awaitNode(hasText(name)).assertExists()
        listOf(R.string.edit_person, R.string.teach_person, R.string.delete_person).forEach { id ->
            awaitNode(hasContentDescription(compose.activity.getString(id, name))).assertHasClickAction()
        }
        tap(R.string.btn_edit)
        awaitNode(hasText(name) and hasSetTextAction()).performTextReplacement("$name Patel")
        awaitNode(hasText("$name Patel") and hasSetTextAction()).assertIsEnabled()
        closeSoftKeyboard()
        tap(R.string.btn_save)
        awaitNode(hasText("$name Patel")).assertExists()
        awaitNode(hasContentDescription(compose.activity.getString(R.string.teach_person, "$name Patel")))
            .assertIsEnabled()
        tap(R.string.btn_teach)
        awaitNode(hasText(label(R.string.nickname_label)) and hasSetTextAction()).performTextInput("Mimi")
        tap(R.string.nickname_add)
        awaitNode(hasText("Mimi")).assertExists()
        awaitNode(hasContentDescription(compose.activity.getString(R.string.remove_named, "Mimi", "$name Patel")))
            .assertHasClickAction()
        tap(R.string.btn_save)
        val search = awaitNode(hasText(label(R.string.search_hint)) and hasSetTextAction())
        search.performTextInput("noSuchPerson")
        awaitNode(hasText(label(R.string.no_match))).assertExists()
        search.performTextReplacement("mimi")
        awaitNode(hasText("$name Patel")).assertExists()
        tap(R.string.btn_delete)
        awaitNode(hasText(label(R.string.btn_cancel)) and hasAnyAncestor(isDialog())).performClick()
        awaitNode(hasText("$name Patel")).assertExists()
        tap(R.string.btn_delete)
        awaitNode(hasText(label(R.string.btn_delete)) and hasAnyAncestor(isDialog())).performClick()
        awaitNode(hasText(label(R.string.msg_no_contacts))).assertExists()
    }

    @Test
    fun rejectedNameCanBeFixedWithoutLosingThePronunciation() {
        fun field(id: Int) = awaitNode(hasText(label(id)) and hasSetTextAction()).performScrollTo()
        awaitNode(hasText(label(R.string.home_empty))).assertExists()
        tap(R.string.btn_add_person)
        field(R.string.hint_exact_name).performTextInput("First")
        tap(R.string.btn_save)
        awaitNode(hasText(label(R.string.home_example))).assertExists()
        tap(R.string.btn_add_person)
        field(R.string.hint_exact_name).performTextInput("First")
        field(R.string.hint_language_variations).performTextInput("Moonlight")
        tap(R.string.btn_save)
        awaitNode(hasText(label(R.string.nickname_conflict))).assertExists()
        field(R.string.hint_exact_name).assertIsEnabled().performTextReplacement("Second")
        awaitNode(hasText("Moonlight") and hasSetTextAction()).assertIsEnabled()
        tap(R.string.btn_save)
        awaitNode(hasText(label(R.string.home_example))).assertExists()
        tap(R.string.btn_find_contact)
        field(R.string.search_hint).performTextInput("Moonlight")
        awaitNode(hasText("Second")).assertExists()
        tap(R.string.btn_edit)
        awaitNode(hasText("Moonlight") and hasSetTextAction()).assertExists()
        awaitNode(hasContentDescription(label(R.string.ui_back))).performClick()
        tap(R.string.btn_delete)
        awaitNode(hasText(label(R.string.btn_delete)) and hasAnyAncestor(isDialog())).performClick()
        awaitNode(hasText(label(R.string.no_match))).assertExists()
        field(R.string.search_hint).performTextClearance()
        awaitNode(hasText("First")).assertExists()
        tap(R.string.btn_delete)
        awaitNode(hasText(label(R.string.btn_delete)) and hasAnyAncestor(isDialog())).performClick()
        awaitNode(hasText(label(R.string.msg_no_contacts))).assertExists()
    }

    @Test
    fun linkingAndRemovingANumberRequireReviewOfTheDisplayedPerson() {
        fun field(id: Int) = awaitNode(hasText(label(id)) and hasSetTextAction()).performScrollTo()
        fun dialogButton(id: Int) = awaitNode(hasText(label(id)) and hasAnyAncestor(isDialog())).performClick()
        val person = "Synthetic Person"
        val number = "+12025550112"
        awaitNode(hasText(label(R.string.home_empty))).assertExists()
        tap(R.string.btn_add_person)
        field(R.string.hint_exact_name).performTextReplacement(person)
        field(R.string.whatsapp_number_label).performTextReplacement(number)
        closeSoftKeyboard()
        tap(R.string.btn_save)
        val confirm = compose.activity.getString(R.string.whatsapp_number_confirm, person, number)
        awaitNode(hasText(confirm) and hasAnyAncestor(isDialog())).assertIsDisplayed()
        dialogButton(R.string.btn_cancel)
        awaitNode(hasText(number) and hasSetTextAction()).assertIsEnabled()
        tap(R.string.btn_save)
        dialogButton(R.string.whatsapp_number_save)
        awaitNode(hasText(label(R.string.home_example))).assertExists()
        tap(R.string.btn_find_contact)
        val ending = compose.activity.getString(R.string.whatsapp_number_ending, number.takeLast(4))
        awaitNode(hasText(ending)).assertExists()
        tap(R.string.btn_edit)
        awaitNode(hasText(number) and hasSetTextAction()).performScrollTo().performTextClearance()
        closeSoftKeyboard()
        tap(R.string.btn_save)
        val remove = compose.activity.getString(R.string.whatsapp_number_remove, person, number)
        awaitNode(hasText(remove) and hasAnyAncestor(isDialog())).assertIsDisplayed()
        dialogButton(R.string.whatsapp_number_unlink)
        awaitNode(hasText(person)).assertExists()
        compose.onAllNodes(hasText(ending)).assertCountEquals(0)
        tap(R.string.btn_delete)
        dialogButton(R.string.btn_delete)
        awaitNode(hasText(label(R.string.msg_no_contacts))).assertExists()
    }

    @Test
    fun longNameCannotClipTheNumberOrTheOwnershipWarning() {
        val person = "Synthetic ".repeat(160) + "Last"
        val number = "+12025550112"
        tap(R.string.btn_add_person)
        awaitNode(hasText(label(R.string.hint_exact_name)) and hasSetTextAction())
            .performScrollTo().performTextReplacement(person)
        awaitNode(hasText(label(R.string.whatsapp_number_label)) and hasSetTextAction())
            .performScrollTo().performTextReplacement(number)
        closeSoftKeyboard()
        tap(R.string.btn_save)
        val message = compose.activity.getString(R.string.whatsapp_number_confirm, person, number)
        val layouts = mutableListOf<TextLayoutResult>()
        awaitNode(hasText(message) and hasAnyAncestor(isDialog()))
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        // A text match alone also passes when the number is clipped beneath the dialog.
        assertFalse("Review text was truncated", layouts.single().hasVisualOverflow)
        val body = awaitNode(hasScrollAction() and hasAnyAncestor(isDialog()))
        val range = body.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue(range.maxValue() > 0f)
        body.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, range.maxValue()) }
        compose.waitUntil(5_000) { range.value() == range.maxValue() }
        awaitNode(hasText(label(R.string.whatsapp_number_save)) and hasAnyAncestor(isDialog()))
            .assertIsDisplayed()
        awaitNode(hasText(label(R.string.btn_cancel)) and hasAnyAncestor(isDialog()))
            .assertIsDisplayed().performClick()
        awaitNode(hasText(number) and hasSetTextAction()).assertIsEnabled()
    }

    @Test
    fun unsavedDraftSurvivesActivityRecreation() {
        val draft = "Draft ${System.nanoTime()}"
        val exactName = label(R.string.hint_exact_name)
        val back = label(R.string.ui_back)
        val monitor = ActivityLifecycleMonitorRegistry.getInstance()
        fun resumedEditor() = monitor.getActivitiesInStage(Stage.RESUMED)
            .filterIsInstance<ContactSetupActivity>().singleOrNull()

        // Open through the real task. A second ActivityScenario launches a new task
        // and can destroy the MainActivity owned by the Compose test rule.
        tap(R.string.btn_add_person)
        awaitNode(hasText(exactName) and hasSetTextAction()).performTextInput(draft)
        val first = compose.runOnIdle { checkNotNull(resumedEditor()).also { it.recreate() } }
        compose.waitUntil(10_000) {
            var recreated = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                recreated = resumedEditor()?.let { it !== first && first.isDestroyed } == true
            }
            recreated
        }
        awaitNode(hasText(draft) and hasSetTextAction()).assertExists()
        awaitNode(hasContentDescription(back)).performClick()
        awaitNode(hasText(label(R.string.home_empty))).assertExists()
    }

    @Test
    fun languageSelectionTranslatesHome() {
        awaitNode(hasContentDescription(label(R.string.btn_language))).performClick()
        awaitNode(hasText("বাংলা")).performClick()
        awaitNode(hasText("কার সঙ্গে কথা বলবেন?")).assertExists()
        awaitNode(hasContentDescription("ভাষা")).performClick()
        awaitNode(hasText("हिन्दी")).performClick()
        awaitNode(hasText("किससे बात करनी है?")).assertExists()
    }

    @Test
    fun microphoneRequiresUserPermission() {
        val denied = PackageManager.PERMISSION_DENIED
        assertEquals("Requires an isolated test profile with microphone permission initially denied.",
            denied, compose.activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        awaitNode(hasContentDescription(label(R.string.home_speak))).performClick()
        compose.waitUntil(8_000) {
            automation.rootInActiveWindow?.packageName?.toString()?.contains("permissioncontroller") == true
        }
        assertEquals(denied, compose.activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
        // Leave the microphone denied. Never grant permissions or record audio in this test.
        automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        awaitNode(hasText(label(R.string.widget_permission_missing))).assertIsDisplayed()
        awaitNode(hasText(label(R.string.ui_close))).performClick()
        awaitNode(hasContentDescription(label(R.string.home_speak))).assertExists()
    }
}
