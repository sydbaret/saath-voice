package `in`.saath.voice.ui

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import `in`.saath.voice.R
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.ContactRepair
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// A presentation fixture. Never opens an address book or performs a real removal.
@RunWith(AndroidJUnit4::class)
class DirectoryUiTest {
    @get:Rule val compose = createComposeRule()
    private val state = mutableStateOf<ContactsState>(ContactsState.Loading)
    private val ready get() = state.value as ContactsState.Ready
    private var confirmations = 0
    private var repaired: String? = null
    private var recoveries = 0

    private fun label(id: Int, vararg args: Any) =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    private fun show(initial: ContactsState, fontScale: Float = 1f) {
        state.value = initial
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                SaathTheme {
                    ContactsScreen(
                        modifier = Modifier.width(320.dp), state = state.value, back = {}, retry = {},
                        recover = { recoveries++ }, repair = { repaired = it },
                        edit = {}, teach = {}, search = { state.value = ready.copy(query = it) },
                        requestRemoval = { state.value = ready.copy(pending = it) },
                        confirmRemoval = { confirmations++; state.value = ready.copy(deleting = true) }
                    )
                }
            }
        }
    }

    private fun dialog(text: String) = compose.onNode(hasText(text) and hasAnyAncestor(isDialog()))

    @Test fun duplicateNameRemovalKeepsTheSelectedIdentityThroughFailure() {
        val name = "Sample"
        val first = Contact(name, whatsAppNumber = "+12025550101")
        val second = Contact(name, whatsAppNumber = "+12025550102", nicknamesList = listOf("Second"),
            languageVariations = "Unreviewed")
        val ending = label(R.string.whatsapp_number_ending, "0102")
        show(ContactsState.Ready(listOf(first, second)))
        compose.onNodeWithText("Second").assertDoesNotExist()
        compose.onNodeWithText(label(R.string.btn_delete)).assertDoesNotExist()
        val row = hasText(name) and hasContentDescription(ending) and hasClickAction()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(row)
        compose.onNode(row).assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithText("Second").assertExists()
        compose.onNodeWithText("Unreviewed").assertDoesNotExist()
        compose.onNodeWithText(label(R.string.btn_delete)).assertDoesNotExist()
        compose.onNodeWithContentDescription(label(R.string.directory_more_person, name))
            .performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription(label(R.string.delete_person, name)).performClick()
        compose.runOnIdle {
            assertEquals(Removal.Person(second), ready.pending)
            assertEquals(0, confirmations)
        }
        dialog(ending).assertExists()
        dialog(label(R.string.btn_delete)).performClick()
        dialog(label(R.string.btn_delete)).assertIsNotEnabled()
        dialog(label(R.string.btn_cancel)).assertIsNotEnabled()
        compose.runOnIdle {
            assertEquals(1, confirmations)
            state.value = ready.copy(deleting = false, deleteFailed = true)
        }
        dialog(label(R.string.delete_failed)).assertExists()
        dialog(label(R.string.msg_confirm_delete, name)).assertExists()
        dialog(ending).assertExists()
        dialog(label(R.string.btn_cancel)).performClick()
        compose.runOnIdle {
            assertEquals(null, ready.pending)
            assertEquals(1, confirmations)
        }
    }

    @Test fun bulkRemovalOnlyAppearsForTheFullListAndCanBeCancelled() {
        val repair = ContactRepair("repair:test", Contact(""), "Unreviewed")
        show(ContactsState.Ready(listOf(Contact("Sample")), query = "Sam", repairs = listOf(repair)))
        val options = compose.onNodeWithContentDescription(label(R.string.directory_more))
        options.assertDoesNotExist()
        compose.onNodeWithContentDescription(label(R.string.directory_clear_search)).performClick()
        compose.onNodeWithText(label(R.string.btn_clear_all)).assertDoesNotExist()
        options.performClick()
        compose.onNodeWithText(label(R.string.btn_clear_all)).performClick()
        compose.runOnIdle { assertEquals(Removal.All, ready.pending) }
        dialog(label(R.string.msg_confirm_clear)).assertExists()
        dialog(label(R.string.directory_repairs_kept)).assertExists()
        dialog(label(R.string.btn_cancel)).performClick()
        compose.runOnIdle { assertEquals(0, confirmations) }
    }

    @Test fun unreadableContactsRequireAnExplicitRecoveryAndRepairSelection() {
        show(ContactsState.Error(mayRecover = true))
        compose.onNodeWithText(label(R.string.unreadable_import)).assertExists()
        compose.onNodeWithText(label(R.string.recover_import)).performScrollTo().performClick()
        val repair = ContactRepair("repair:test", Contact(""), "Unreviewed")
        compose.runOnIdle {
            assertEquals(1, recoveries)
            state.value = ContactsState.Ready(emptyList(), repairs = listOf(repair))
        }
        compose.onNodeWithText("Unreviewed").assertDoesNotExist()
        val review = hasText(label(R.string.review_record, 1))
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(review)
        compose.onNode(review).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(repair.key, repaired) }
    }

    @Test fun longNameExpandsInFullAndActionsStayReachableAtLargeText() {
        val person = "নমুনা ".repeat(18) + "শেষ"
        show(ContactsState.Ready(listOf(Contact(person))), fontScale = 2f)
        val row = hasText(person) and hasClickAction()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(row)
        compose.onNode(row).performClick()
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(person, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertFalse(layouts.single().hasVisualOverflow)
        listOf(R.string.edit_person, R.string.teach_person, R.string.directory_more_person).forEach { id ->
            compose.onNodeWithContentDescription(label(id, person)).performScrollTo().assertIsDisplayed()
                .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        }
    }
}
