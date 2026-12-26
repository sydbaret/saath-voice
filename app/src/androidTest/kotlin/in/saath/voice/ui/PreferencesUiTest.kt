package `in`.saath.voice.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import `in`.saath.voice.R
import `in`.saath.voice.backend.BackendState
import `in`.saath.voice.backend.BridgeIssue
import `in`.saath.voice.language.Language
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PreferencesUiTest {
    @get:Rule val compose = createComposeRule()
    private val backend = mutableStateOf(BackendState())
    private val actions = mutableListOf<String>()
    private fun label(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)
    private fun text(id: Int) = compose.onNodeWithText(label(id))
    private fun button(id: Int) = compose.onNode(hasText(label(id)) and hasClickAction())
    private fun tap(id: Int) = button(id).performScrollTo().assertIsDisplayed()
        .assertHeightIsAtLeast(48.dp).performClick()

    @Composable
    private fun Preferences() {
        SaathTheme {
            SettingsScreen(
                state = backend.value, back = {}, language = Language.HINDI,
                chooseLanguage = { actions.add("language") }, contacts = { actions.add("contacts") },
                accessibility = { actions.add("access") }, connect = { _, _ -> actions.add("connect") },
                disconnect = { actions.add("android") }, unpair = { actions.add("forget") }
            )
        }
    }

    @Test fun languageOptionsAreSingleSelectAndUseTheirOwnScripts() {
        val selected = mutableStateOf(Language.HINDI)
        compose.setContent {
            SaathTheme { LanguageScreen(selected = selected.value, back = {}, choose = { selected.value = it }) }
        }
        val choices = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
        val names = listOf("English", "हिन्दी", "বাংলা", "ಕನ್ನಡ", "தமிழ்", "తెలుగు", "ଓଡ଼ିଆ", "മലയാളം", "ਪੰਜਾਬੀ", "অসমীয়া")
        choices.assertCountEquals(names.size)
        names.forEachIndexed { index, name ->
            choices[index].performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
                .assertTextEquals(name).assertIsEnabled()
        }
        button(R.string.language_hi).assertIsSelected()
        tap(R.string.language_bn)
        button(R.string.language_bn).assertIsSelected()
        button(R.string.language_hi).assertIsNotSelected()
    }

    @Test fun voiceDisclosureAndActionsFollowTheActiveProvider() {
        compose.setContent { Preferences() }
        text(R.string.voice_explanation).performScrollTo().assertIsDisplayed()
        button(R.string.use_android).assertDoesNotExist()
        text(R.string.sarvam_privacy).assertDoesNotExist()
        compose.runOnIdle {
            backend.value = BackendState(provider = "saaras", connected = true, paired = true, generation = 1)
        }
        text(R.string.voice_explanation).assertDoesNotExist()
        text(R.string.sarvam_privacy).performScrollTo().assertIsDisplayed()
        button(R.string.setup_sarvam).assertDoesNotExist()
        tap(R.string.btn_disconnect)
        compose.runOnIdle { assertEquals(listOf("android"), actions) }
    }

    @Test fun failedPairingShowsSpecificRecoveryEvenWhenAndroidIsStillAvailable() {
        compose.setContent { Preferences() }
        val messages = mapOf(
            BridgeIssue.CERTIFICATE to R.string.bridge_certificate_error,
            BridgeIssue.UNREACHABLE to R.string.connection_failed,
            BridgeIssue.INCOMPATIBLE to R.string.bridge_old,
            BridgeIssue.UNCONFIGURED to R.string.bridge_missing,
            BridgeIssue.CODE to R.string.bridge_code_error
        )
        messages.forEach { (issue, message) ->
            compose.runOnIdle { backend.value = BackendState(issue = issue) }
            text(message).performScrollTo().assertIsDisplayed()
            text(R.string.voice_provider_android).assertExists()
            button(R.string.use_android).assertDoesNotExist()
        }
        compose.runOnIdle { assertEquals(emptyList<String>(), actions) }
    }

    @Test fun expiredSpeechStaysPausedUntilAnExplicitChoice() {
        backend.value = BackendState(provider = "saaras", issue = BridgeIssue.EXPIRED)
        compose.setContent { Preferences() }
        text(R.string.speech_paused).performScrollTo().assertIsDisplayed()
        text(R.string.bridge_expired).performScrollTo().assertIsDisplayed()
        text(R.string.bridge_steps).assertDoesNotExist()
        tap(R.string.setup_sarvam)
        text(R.string.sarvam_privacy).performScrollTo().assertIsDisplayed()
        text(R.string.bridge_steps).performScrollTo().assertIsDisplayed()
        button(R.string.connect_sarvam).assertIsNotEnabled()
        tap(R.string.setup_sarvam)
        tap(R.string.use_android)
        compose.runOnIdle { assertEquals(listOf("android"), actions) }
    }

    @Test fun pairingCodeIsNeitherRestoredNorSubmittedTwice() {
        backend.value = BackendState(paired = true)
        val restore = StateRestorationTester(compose)
        restore.setContent { Preferences() }
        tap(R.string.setup_sarvam)
        fun typeCode() = compose.onNode(hasSetTextAction()).performScrollTo().performTextReplacement("0".repeat(8))
        typeCode()
        button(R.string.connect_sarvam).assertIsEnabled()
        restore.emulateSavedInstanceStateRestore()
        val submit = button(R.string.connect_sarvam)
        submit.assertIsNotEnabled()
        typeCode()
        submit.performScrollTo().assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick) {
            it()
            it()
        }
        submit.assertIsNotEnabled()
        compose.runOnIdle { assertEquals(listOf("connect"), actions) }
    }

    @Test fun forgettingNeedsFreshConfirmationIfTheSessionChanges() {
        backend.value = BackendState(provider = "saaras", connected = true, paired = true)
        compose.setContent { Preferences() }
        tap(R.string.btn_unpair)
        text(R.string.forget_explanation).assertExists()
        compose.runOnIdle { backend.value = backend.value.copy(generation = 1) }
        button(R.string.forget_confirm).assertDoesNotExist()
        tap(R.string.btn_unpair)
        button(R.string.forget_confirm).performScrollTo().performSemanticsAction(SemanticsActions.OnClick) {
            it()
            it()
        }
        compose.runOnIdle { assertEquals(listOf("forget"), actions) }
    }

    @Test fun linksAndConsentKeepSeparateActions() {
        compose.setContent { Preferences() }
        text(R.string.contact_storage_notice).assertDoesNotExist()
        tap(R.string.language_hi)
        tap(R.string.btn_find_contact)
        tap(R.string.privacy_details)
        text(R.string.contact_storage_notice).performScrollTo().assertIsDisplayed()
        tap(R.string.accessibility_open)
        text(R.string.accessibility_disclosure).assertExists()
        compose.runOnIdle { assertEquals(listOf("language", "contacts"), actions) }
        tap(R.string.accessibility_continue)
        compose.runOnIdle { assertEquals(listOf("language", "contacts", "access"), actions) }
    }
}
