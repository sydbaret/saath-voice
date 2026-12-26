package `in`.saath.voice.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import `in`.saath.voice.R
import org.junit.Assert.assertEquals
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

    @Test
    fun optionalAccessCanBeDeclinedAndPairingNeedsBothInputs() {
        awaitNode(hasContentDescription(label(R.string.btn_settings))).performClick()
        awaitNode(hasText(label(R.string.connect_sarvam)) and hasClickAction())
            .performScrollTo().assertIsNotEnabled()
        repeat(2) {
            tap(R.string.accessibility_open)
            awaitNode(hasText(label(R.string.accessibility_disclosure))).assertExists()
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
        awaitNode(hasText(label(R.string.hint_exact_name)) and hasSetTextAction()).performTextInput(name)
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
        tap(R.string.btn_save)
        awaitNode(hasText("$name Patel")).assertExists()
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
