package `in`.saath.voice.ui
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import `in`.saath.voice.R
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
@RunWith(AndroidJUnit4::class)
class LanguageAndTouchRecoveryTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()
    private fun label(id: Int) = compose.activity.getString(id)
    private fun tap(id: Int) = compose.onNode(hasText(label(id)) and hasClickAction())
        .performScrollTo().performClick()
    @Test
    fun emptyDirectoryShowsEmptyText() {
        compose.onNode(hasText(label(R.string.home_empty))).assertIsDisplayed()
    }
    @Test
    fun bothHindiAndBengaliAndEnglishSupported() {
        tap(R.string.btn_language)
        compose.onNode(hasText("English")).performClick()
        compose.onNode(hasText(label(R.string.home_empty))).assertIsDisplayed()
        tap(R.string.btn_language)
        compose.onNode(hasText("বাংলা")).performClick()
        compose.onNode(hasText(label(R.string.home_empty))).assertIsDisplayed()
        tap(R.string.btn_language)
        compose.onNode(hasText("हिन्दी")).performClick()
        compose.onNode(hasText(label(R.string.home_empty))).assertIsDisplayed()
    }
}
