package `in`.saath.voice.ui

import android.Manifest
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.ContactRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.koin.core.context.GlobalContext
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

    private fun home() = awaitNode(hasContentDescription(label(R.string.home_speak)) and hasClickAction())
    private fun addContact() = awaitNode(hasContentDescription(label(R.string.btn_add_person)) and hasClickAction())
        .performScrollTo().performClick()

    private fun tap(id: Int) {
        val node = awaitNode(hasText(label(id)) and hasClickAction())
        if (!node.isDisplayed()) node.performScrollTo()
        node.assertIsDisplayed().performClick()
    }

    private fun expand(name: String) {
        awaitNode(hasContentDescription(compose.activity.getString(R.string.contact_details, name))).performScrollTo().performClick()
    }

    private fun requestRemoval(name: String) {
        expand(name)
        awaitNode(hasContentDescription(compose.activity.getString(R.string.directory_more_person, name)))
            .assertHasClickAction().performScrollTo().performClick()
        awaitNode(hasContentDescription(compose.activity.getString(R.string.delete_person, name)) and
            hasText(label(R.string.btn_delete))).assertHasClickAction().performClick()
    }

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
        awaitNode(hasContentDescription(label(R.string.btn_settings)) and hasClickAction()).performClick()
        compose.onAllNodes(hasText(label(R.string.connect_sarvam))).assertCountEquals(0)
        tap(R.string.setup_sarvam)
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
        home().assertExists()
    }

    @Test
    fun contactSurvivesEditingAndNicknameSearch() {
        val name = "Maya " + System.nanoTime()
        // Run against an empty test install. Never operate on an existing address book.
        home().assertIsDisplayed()
        tap(R.string.btn_find_contact)
        awaitNode(hasText(label(R.string.msg_no_contacts))).assertExists()
        awaitNode(hasContentDescription(label(R.string.ui_back))).performClick()
        addContact()
        tap(R.string.btn_save)
        awaitNode(hasText(label(R.string.err_exact_name_required))).assertExists()
        // Finish single-line input before scrolling to Save. IME insets move its tap target.
        awaitNode(labeledInput(label(R.string.hint_exact_name))).performTextInput(name)
        awaitNode(hasText(name) and hasSetTextAction()).assertIsEnabled()
        closeSoftKeyboard()
        tap(R.string.btn_save)
        home().assertIsDisplayed()
        compose.onAllNodes(hasText(name, substring = true)).assertCountEquals(0)
        tap(R.string.btn_find_contact)
        awaitNode(hasText(name)).assertExists()
        expand(name)
        listOf(R.string.edit_person, R.string.teach_person).forEach { id ->
            awaitNode(hasContentDescription(compose.activity.getString(id, name))).assertHasClickAction()
        }
        tap(R.string.btn_edit)
        awaitNode(hasText(name) and hasSetTextAction()).performTextReplacement("$name Patel")
        awaitNode(hasText("$name Patel") and hasSetTextAction()).assertIsEnabled()
        closeSoftKeyboard()
        tap(R.string.btn_save)
        awaitNode(hasText("$name Patel")).assertExists()
        expand("$name Patel")
        awaitNode(hasContentDescription(compose.activity.getString(R.string.teach_person, "$name Patel")))
            .assertIsEnabled()
        tap(R.string.btn_teach)
        awaitNode(labeledInput(label(R.string.nickname_label))).performTextInput("Mimi")
        tap(R.string.nickname_add)
        awaitNode(hasText("Mimi")).assertExists()
        awaitNode(hasContentDescription(compose.activity.getString(R.string.remove_named, "Mimi", "$name Patel")))
            .assertHasClickAction()
        tap(R.string.btn_save)
        val search = awaitNode(labeledInput(label(R.string.search_hint)))
        search.performTextInput("noSuchPerson")
        awaitNode(hasText(label(R.string.no_match))).assertExists()
        search.performTextReplacement("mimi")
        awaitNode(hasText("$name Patel")).assertExists()
        requestRemoval("$name Patel")
        awaitNode(hasText(label(R.string.btn_cancel)) and hasAnyAncestor(isDialog())).performClick()
        awaitNode(hasText("$name Patel")).assertExists()
        requestRemoval("$name Patel")
        awaitNode(hasText(label(R.string.btn_delete)) and hasAnyAncestor(isDialog())).performClick()
        awaitNode(hasText(label(R.string.msg_no_contacts))).assertExists()
    }

    @Test
    fun rejectedNameCanBeFixedWithoutLosingThePronunciation() {
        fun field(id: Int) = awaitNode(labeledInput(label(id))).performScrollTo()
        home().assertIsDisplayed()
        addContact()
        field(R.string.hint_exact_name).performTextInput("First")
        closeSoftKeyboard()
        tap(R.string.btn_save)
        home().assertIsDisplayed()
        addContact()
        field(R.string.hint_exact_name).performTextInput("First")
        closeSoftKeyboard()
        tap(R.string.editor_pronunciation)
        field(R.string.hint_language_variations).performTextInput("Moonlight")
        closeSoftKeyboard()
        tap(R.string.btn_save)
        awaitNode(hasText(label(R.string.nickname_conflict))).assertExists()
        field(R.string.hint_exact_name).assertIsEnabled().performTextReplacement("Second")
        awaitNode(hasText("Moonlight") and hasSetTextAction()).assertIsEnabled()
        closeSoftKeyboard()
        tap(R.string.btn_save)
        home().assertIsDisplayed()
        tap(R.string.btn_find_contact)
        field(R.string.search_hint).performTextInput("Moonlight")
        closeSoftKeyboard()
        awaitNode(hasText("Second")).assertExists()
        expand("Second")
        tap(R.string.btn_edit)
        tap(R.string.editor_pronunciation)
        awaitNode(hasText("Moonlight") and hasSetTextAction()).assertExists()
        awaitNode(hasContentDescription(label(R.string.ui_back))).performClick()
        requestRemoval("Second")
        awaitNode(hasText(label(R.string.btn_delete)) and hasAnyAncestor(isDialog())).performClick()
        awaitNode(hasText(label(R.string.no_match))).assertExists()
        field(R.string.search_hint).performTextClearance()
        awaitNode(hasText("First")).assertExists()
        requestRemoval("First")
        awaitNode(hasText(label(R.string.btn_delete)) and hasAnyAncestor(isDialog())).performClick()
        awaitNode(hasText(label(R.string.msg_no_contacts))).assertExists()
    }

    @Test
    fun linkingAndRemovingANumberRequireReviewOfTheDisplayedPerson() {
        fun field(id: Int) = awaitNode(labeledInput(label(id))).performScrollTo()
        fun dialogButton(id: Int) = awaitNode(hasText(label(id)) and hasAnyAncestor(isDialog())).performClick()
        val person = "Synthetic Person"
        val number = "+12025550112"
        home().assertIsDisplayed()
        addContact()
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
        home().assertIsDisplayed()
        tap(R.string.btn_find_contact)
        val ending = compose.activity.getString(R.string.whatsapp_number_ending, number.takeLast(4))
        awaitNode(hasContentDescription(ending)).assertExists()
        awaitNode(hasText(person) and hasClickAction()).performClick()
        dialogButton(R.string.choose_video)
        awaitNode(hasText(label(R.string.confirm_link_call))).performScrollTo().assertIsDisplayed()
        awaitNode(hasText(number)).performScrollTo().assertIsDisplayed()
        dialogButton(R.string.btn_cancel)
        tap(R.string.btn_find_contact)
        awaitNode(hasContentDescription(ending)).assertExists()
        expand(person)
        tap(R.string.btn_edit)
        awaitNode(hasText(number) and hasSetTextAction()).performScrollTo().performTextClearance()
        closeSoftKeyboard()
        tap(R.string.btn_save)
        val remove = compose.activity.getString(R.string.whatsapp_number_remove, person, number)
        awaitNode(hasText(remove) and hasAnyAncestor(isDialog())).assertIsDisplayed()
        dialogButton(R.string.whatsapp_number_unlink)
        awaitNode(hasText(person)).assertExists()
        compose.onAllNodes(hasContentDescription(ending)).assertCountEquals(0)
        requestRemoval(person)
        dialogButton(R.string.btn_delete)
        awaitNode(hasText(label(R.string.msg_no_contacts))).assertExists()
    }

    @Test
    fun longNameCannotClipTheNumberOrTheOwnershipWarning() {
        val person = "Synthetic ".repeat(160) + "Last"
        val number = "+12025550112"
        addContact()
        awaitNode(labeledInput(label(R.string.hint_exact_name)))
            .performScrollTo().performTextReplacement(person)
        awaitNode(labeledInput(label(R.string.whatsapp_number_label)))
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
        addContact()
        awaitNode(labeledInput(exactName)).performTextInput(draft)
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
        home().assertIsDisplayed()
    }

    @Test
    fun languageSelectionTranslatesHome() {
        awaitNode(hasContentDescription(label(R.string.btn_language))).performClick()
        awaitNode(hasText("বাংলা")).performClick()
        awaitNode(hasContentDescription("বলুন")).assertIsDisplayed()
        awaitNode(hasContentDescription("ভাষা")).performClick()
        awaitNode(hasText("हिन्दी")).performClick()
        awaitNode(hasContentDescription("बोलें")).assertIsDisplayed()
    }

    @Test
    fun sameNameAndEndingStayDistinctWithoutMicrophonePermission() {
        val denied = PackageManager.PERMISSION_DENIED
        val app = compose.activity
        val people = GlobalContext.get().get<ContactRepository>()
        val first = Contact("Maya", whatsAppNumber = "+12025550123")
        val second = Contact("Maya", whatsAppNumber = "+13105550123")
        assertEquals(denied, app.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
        check(runBlocking { people.contacts.first().isEmpty() }) { "Requires an isolated empty directory" }
        fun dialog(id: Int) = awaitNode(hasText(label(id)) and hasAnyAncestor(isDialog()))
        try {
            runBlocking { people.save(first); people.save(second) }
            home().assertIsDisplayed()
            for (action in listOf(R.string.choose_video, R.string.choose_voice, R.string.choose_chat)) {
                tap(R.string.btn_find_contact)
                val firstRow = hasContentDescription(first.whatsAppNumber!!) and hasClickAction()
                val secondRow = hasContentDescription(second.whatsAppNumber!!) and hasClickAction()
                awaitNode(firstRow).assertIsDisplayed()
                awaitNode(secondRow).assertIsDisplayed()
                if (action == R.string.choose_video) {
                    awaitNode(labeledInput(label(R.string.search_hint))).performTextInput("310555")
                    closeSoftKeyboard()
                    compose.onNode(firstRow).assertDoesNotExist()
                }
                awaitNode(secondRow).performScrollTo().performClick()
                dialog(action).performScrollTo().performClick()
                dialog(R.string.open_whatsapp).performScrollTo().assertIsDisplayed()
                awaitNode(hasText(second.whatsAppNumber) and hasAnyAncestor(isDialog()))
                    .performScrollTo().assertIsDisplayed()
                dialog(action).performScrollTo().assertIsDisplayed()
                compose.onAllNodes(hasContentDescription(label(R.string.repeat_question))).assertCountEquals(0)
                dialog(R.string.btn_cancel).performClick()
                home().assertIsDisplayed()
                assertEquals(denied, app.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
            }
        } finally {
            runBlocking { people.delete(first.id, first); people.delete(second.id, second) }
        }
    }

    @Test
    fun openWhatsAppWithoutAContactCanBeCancelledOrInterrupted() {
        tap(R.string.btn_find_contact)
        fun review() {
            awaitNode(hasText(label(R.string.open_whatsapp)) and hasClickAction() and !hasAnyAncestor(isDialog()))
                .performClick()
            awaitNode(hasText(label(R.string.open_whatsapp_only)) and hasAnyAncestor(isDialog())).assertIsDisplayed()
        }
        review()
        awaitNode(hasText(label(R.string.btn_cancel)) and hasAnyAncestor(isDialog())).performClick()
        review()
        compose.runOnIdle {
            val monitor = ActivityLifecycleMonitorRegistry.getInstance()
            monitor.getActivitiesInStage(Stage.RESUMED).filterIsInstance<ContactListActivity>().single().recreate()
        }
        compose.waitUntil(10_000) {
            compose.onAllNodes(isDialog()).fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty()
        }
        awaitNode(hasText(label(R.string.open_whatsapp)) and hasClickAction()).assertIsDisplayed()
        compose.onAllNodes(hasText(label(R.string.open_whatsapp_only))).assertCountEquals(0)
    }

    @Test
    fun microphoneRequiresUserPermission() {
        val denied = PackageManager.PERMISSION_DENIED
        assertEquals("Requires an isolated test profile with microphone permission initially denied.",
            denied, compose.activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        home().performClick()
        compose.waitUntil(8_000) {
            automation.rootInActiveWindow?.packageName?.toString()?.contains("permissioncontroller") == true
        }
        assertEquals(denied, compose.activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
        // Leave the microphone denied. Never grant permissions or record audio in this test.
        automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        awaitNode(hasText(label(R.string.permission_recovery))).assertIsDisplayed()
        awaitNode(hasText(label(R.string.btn_settings)) and hasAnyAncestor(isDialog())).assertIsDisplayed().assertIsEnabled()
        awaitNode(hasText(label(R.string.btn_find_contact)) and hasAnyAncestor(isDialog())).performClick()
        awaitNode(hasText(label(R.string.title_contact_list))).assertIsDisplayed()
        awaitNode(hasContentDescription(label(R.string.ui_back))).performClick()
        home().assertExists()
        assertEquals(denied, compose.activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
    }
}
