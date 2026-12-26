package `in`.saath.voice.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import `in`.saath.voice.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LanguageAndTouchRecoveryTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun await(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        compose.waitUntil(10_000) {
            compose.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).size == 1
        }
        return compose.onNode(matcher)
    }

    @Test fun emptyDirectoryExplainsHowToStart() {
        await(hasText(compose.activity.getString(R.string.btn_find_contact)) and hasClickAction()).performClick()
        await(hasText(compose.activity.getString(R.string.msg_no_contacts))).assertIsDisplayed()
        await(hasText(compose.activity.getString(R.string.btn_add_person)) and hasClickAction()).assertIsEnabled()
    }

    @Test fun languageChoiceChangesHomeAndKeepsTheMicrophoneAccessible() {
        listOf("English", "বাংলা", "हिन्दी").forEach { language ->
            await(hasContentDescription(compose.activity.getString(R.string.btn_language))).performClick()
            await(hasText(language) and isSelectable()).performClick()
            await(hasText(language) and hasClickAction() and !isSelectable()).assertIsDisplayed()
            await(hasContentDescription(compose.activity.getString(R.string.home_speak))).assertIsEnabled()
        }
    }
}
