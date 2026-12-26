package `in`.saath.voice.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import `in`.saath.voice.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// At every text size the field must expose its localized label to accessibility.
internal fun labeledInput(label: String): SemanticsMatcher =
    hasContentDescription(label) and hasSetTextAction()

@RunWith(AndroidJUnit4::class)
class ContactEditorUiTest {
    @get:Rule val compose = createComposeRule()
    private val state = mutableStateOf(EditorState.Editing(ContactDraft()))
    private val names = mutableListOf<String>()
    private var stops = 0

    private fun label(id: Int, vararg args: String) =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    private fun button(id: Int) = compose.onNode(hasText(label(id)) and hasClickAction())
    private fun field(id: Int) = compose.onNode(labeledInput(label(id)))
    private fun dialogButton(id: Int) = compose.onNode(hasText(label(id)) and hasClickAction() and hasAnyAncestor(isDialog()))

    // Exercise rendered states in isolation, without a directory or a microphone.
    private fun show(visible: EditorState.Editing, teach: Boolean = false) {
        state.value = visible
        compose.setContent {
            SaathTheme {
                EditorScreen(
                    state = state.value, title = if (teach) R.string.btn_teach else R.string.dialog_title_edit,
                    back = {}, retry = {}, save = {}
                ) { editing ->
                    val change: (ContactDraft) -> Unit = { state.value = editing.copy(draft = it, error = null) }
                    if (teach) {
                        NicknameForm(
                            state = editing, change = change, add = { names.add(it) }, speak = {},
                            cancel = { stops++; state.value = editing.copy(speech = null) }
                        )
                    } else {
                        ContactForm(
                            state = editing, change = change, add = { names.add(it) },
                            review = { _, _ -> }, replace = { state.value = editing.copy(replacementConfirmed = it) }
                        )
                    }
                }
            }
        }
    }

    @Test
    fun helpFollowsFocusAndErrorsTakePrecedence() {
        show(EditorState.Editing(ContactDraft()))
        compose.onNodeWithText(label(R.string.contact_help)).assertDoesNotExist()
        compose.onNodeWithText(label(R.string.whatsapp_number_help)).assertDoesNotExist()
        field(R.string.hint_exact_name).performScrollTo().performClick()
        compose.onNodeWithText(label(R.string.contact_help)).assertExists()
        field(R.string.whatsapp_number_label).performScrollTo().performClick()
        compose.onNodeWithText(label(R.string.contact_help)).assertDoesNotExist()
        compose.onNodeWithText(label(R.string.whatsapp_number_help)).assertExists()
        compose.runOnIdle { state.value = state.value.copy(error = R.string.whatsapp_number_invalid) }
        compose.onNodeWithText(label(R.string.whatsapp_number_help)).assertDoesNotExist()
        compose.onNodeWithText(label(R.string.whatsapp_number_invalid)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun conflictRevealsPopulatedGroupsWithoutChangingTheDraft() {
        val draft = ContactDraft(
            exactName = "Synthetic", languageVariations = "Moonlight", relationship = "Sibling",
            nicknames = listOf("Moon")
        )
        show(EditorState.Editing(draft))
        field(R.string.hint_exact_name).assertIsEnabled()
        field(R.string.whatsapp_number_label).assertIsEnabled()
        field(R.string.hint_language_variations).assertDoesNotExist()
        field(R.string.relationship_label).assertDoesNotExist()
        field(R.string.nickname_label).assertDoesNotExist()
        compose.runOnIdle { state.value = state.value.copy(error = R.string.nickname_conflict) }
        compose.onNodeWithText(label(R.string.nickname_conflict)).assertIsDisplayed()
        field(R.string.hint_language_variations).performScrollTo().assertIsEnabled().assert(hasText("Moonlight"))
        field(R.string.relationship_label).performScrollTo().assertIsEnabled().assert(hasText("Sibling"))
        field(R.string.nickname_label).performScrollTo().assertIsEnabled()
        compose.onNodeWithText("Moon").assertExists()
        compose.runOnIdle { assertEquals(draft, state.value.draft) }
    }

    @Test
    fun repairNeedsIndependentReplacementAndPronunciationReview() {
        val draft = ContactDraft(exactName = "Synthetic", languageVariations = "Moonlight", reviewVariations = false)
        show(EditorState.Editing(draft, repairSource = "Synthetic original", replacementConfirmed = false))
        button(R.string.btn_save).assertIsDisplayed().assertIsNotEnabled()
        button(R.string.editor_pronunciation).performScrollTo().performClick()
        field(R.string.hint_language_variations).assertDoesNotExist()
        compose.onNodeWithText(label(R.string.replace_import_document))
            .performScrollTo().assertIsOff().performClick()
        button(R.string.btn_save).assertIsDisplayed().assertIsEnabled()
        compose.runOnIdle { state.value = state.value.copy(error = R.string.review_required) }
        compose.onNodeWithText(label(R.string.review_required)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(label(R.string.review_pronunciations))
            .performScrollTo().assertIsOff().performClick().assertIsOn()
        compose.runOnIdle {
            assertEquals(true, state.value.replacementConfirmed)
            assertEquals(draft.copy(reviewVariations = true), state.value.draft)
        }
    }

    @Test
    fun listeningHasStopAndTranscriptNeedsAnExplicitDecision() {
        val draft = ContactDraft(exactName = "Synthetic")
        show(EditorState.Editing(draft, speech = NicknameSpeech.Listening), teach = true)
        button(R.string.btn_save).assertDoesNotExist()
        button(R.string.voice_stop_label).performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        field(R.string.nickname_label).assertIsEnabled()
        repeat(2) { pass ->
            compose.runOnIdle { state.value = state.value.copy(speech = NicknameSpeech.Review("Moon")) }
            compose.onNodeWithText(label(R.string.editor_review_nickname, "Moon", draft.exactName)).assertExists()
            val choice = if (pass == 0) dialogButton(R.string.btn_cancel)
                else dialogButton(R.string.nickname_add).performScrollTo()
            choice.assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        }
        compose.runOnIdle {
            assertEquals(2, stops)
            assertEquals(listOf("Moon"), names)
        }
    }

    @Test
    fun removalCanBeCancelledBeforeTheDraftChanges() {
        val draft = ContactDraft(exactName = "Synthetic", nicknames = listOf("Moon", "Star"))
        show(EditorState.Editing(draft), teach = true)
        repeat(2) { pass ->
            compose.onNodeWithContentDescription(label(R.string.remove_named, "Moon", draft.exactName))
                .performScrollTo().performClick()
            compose.runOnIdle { assertEquals(draft, state.value.draft) }
            val choice = if (pass == 0) dialogButton(R.string.btn_cancel)
                else dialogButton(R.string.remove_nickname).performScrollTo()
            choice.assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        }
        compose.runOnIdle { assertEquals(listOf("Star"), state.value.draft.nicknames) }
    }
}
