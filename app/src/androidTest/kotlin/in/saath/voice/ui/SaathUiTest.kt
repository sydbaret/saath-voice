package `in`.saath.voice.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import `in`.saath.voice.R
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SaathUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun label(id: Int) = compose.activity.getString(id)

    private fun awaitNode(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        compose.waitUntil(10_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().size == 1 }
        return compose.onNode(matcher)
    }

    private fun tap(id: Int) = awaitNode(hasText(label(id)) and hasClickAction()).performScrollTo().performClick()

    @Test
    fun contactSurvivesEditingAndNicknameSearch() {
        val name = "Maya " + System.nanoTime()
        // Run against an empty test install. Never operate on an existing address book.
        tap(R.string.btn_find_contact)
        awaitNode(hasText(label(R.string.msg_no_contacts))).assertExists()
        awaitNode(hasContentDescription(label(R.string.ui_back))).performClick()
        tap(R.string.btn_add_person)
        tap(R.string.btn_save)
        awaitNode(hasText(label(R.string.err_exact_name_required))).assertExists()
        awaitNode(hasText(label(R.string.hint_exact_name)) and hasSetTextAction()).performTextInput(name)
        tap(R.string.btn_save)
        tap(R.string.btn_find_contact)
        awaitNode(hasText(name)).assertExists()
        tap(R.string.btn_edit)
        awaitNode(hasText(name) and hasSetTextAction()).performTextReplacement("$name Patel")
        tap(R.string.btn_save)
        awaitNode(hasText("$name Patel")).assertExists()
        tap(R.string.btn_teach)
        awaitNode(hasText(label(R.string.nickname_label)) and hasSetTextAction()).performTextInput("Mimi")
        tap(R.string.nickname_add)
        awaitNode(hasText("Mimi")).assertExists()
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
        assumeTrue(compose.activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == denied)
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
