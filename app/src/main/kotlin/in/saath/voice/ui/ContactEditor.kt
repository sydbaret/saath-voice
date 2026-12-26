package `in`.saath.voice.ui

import android.Manifest
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.saath.voice.R
import `in`.saath.voice.domain.interaction.canInteract
import org.koin.androidx.viewmodel.ext.android.viewModel

class ContactSetupActivity : AppCompatActivity() {
    private val model: ContactEditorViewModel by viewModel()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render {
            val state by model.state.collectAsStateWithLifecycle()
            EditorScreen(
                state = state, title = if (intent.hasExtra(TeachAnotherNameActivity.EXTRA_CONTACT_ID))
                    R.string.dialog_title_edit else R.string.dialog_title_add,
                back = ::finish, retry = model::reload, save = model::save
            ) { editing ->
                editing.repairSource?.let { source ->
                    Text(stringResource(R.string.repair_instructions))
                    SelectionContainer { Text(source, style = MaterialTheme.typography.bodyMedium) }
                    editing.replacementConfirmed?.let { confirmed ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                            value = confirmed, enabled = !editing.saving, role = Role.Checkbox,
                            onValueChange = model::confirmDocumentReplacement
                        ), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(confirmed, onCheckedChange = null)
                            Text(stringResource(R.string.replace_import_document))
                        }
                    }
                }
                ContactForm(state = editing, change = model::change)
                editing.numberToReview?.let { number ->
                    val remove = editing.draft.whatsAppNumber.isEmpty()
                    val message = if (remove) R.string.whatsapp_number_remove else R.string.whatsapp_number_confirm
                    AlertDialog(
                        onDismissRequest = { model.reviewNumber(editing, false) },
                        title = { Text(stringResource(R.string.whatsapp_number_review)) },
                        text = { ContactReviewText(stringResource(message, editing.draft.exactName.trim(), number)) },
                        confirmButton = {
                            Button(onClick = { model.reviewNumber(editing, true) }) {
                                Text(stringResource(if (remove) R.string.whatsapp_number_unlink else R.string.whatsapp_number_save))
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { model.reviewNumber(editing, false) }) {
                                Text(stringResource(R.string.btn_cancel))
                            }
                        }
                    )
                }
                if (editing.repairSource != null) {
                    NicknameForm(state = editing, change = model::change, add = model::addNickname,
                        speak = null, cancel = model::cancelSpeech)
                }
            }
        }
    }
}

// Keep the decision controls reachable even when a name or transcript fills the dialog.
@Composable
internal fun ContactReviewText(text: String) {
    Column(Modifier.verticalScroll(rememberScrollState())) { Text(text) }
}

class TeachAnotherNameActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_CONTACT_ID = "extra_contact_id"
    }

    private val model: ContactEditorViewModel by viewModel()
    private var resumed = false
    private var permission: Boolean? = null
    private val microphone = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (resumed) model.permissionResult(it && canInteract()) else permission = it
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getStringExtra(EXTRA_CONTACT_ID) == null) {
            finish()
            return
        }
        render {
            val state by model.state.collectAsStateWithLifecycle()
            EditorScreen(
                state = state, title = R.string.btn_teach,
                back = ::finish, retry = model::reload, save = model::save
            ) { editing ->
                NicknameForm(
                    state = editing, change = model::change, add = model::addNickname,
                    speak = {
                        if (resumed && canInteract() && model.requestSpeech(test = it)) {
                            microphone.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    cancel = model::cancelSpeech
                )
            }
        }
    }

    override fun onPostResume() {
        super.onPostResume()
        resumed = true
        permission?.let { model.permissionResult(it && canInteract()) }
        permission = null
    }

    override fun onPause() {
        resumed = false
        if ((model.state.value as? EditorState.Editing)?.recording == true) model.cancelSpeech()
        super.onPause()
    }

    override fun onStop() {
        permission = null
        model.foregroundLost()
        super.onStop()
    }
}

@Composable
private fun EditorScreen(
    modifier: Modifier = Modifier,
    state: EditorState,
    title: Int,
    back: () -> Unit,
    retry: () -> Unit,
    save: () -> Unit,
    content: @Composable ColumnScope.(EditorState.Editing) -> Unit
) {
    Page(modifier, title, back) {
        when (state) {
            EditorState.Saved -> LaunchedEffect(Unit) { back() }
            EditorState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
            EditorState.Error -> Notice(message = R.string.load_failed, retry = retry)
            is EditorState.Editing -> {
                if (state.stale) {
                    Notice(message = R.string.contact_changed, retry = retry)
                    return@Page
                }
                content(state)
                state.error?.let {
                    Text(stringResource(it), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.error)
                }
                Button(
                    onClick = save, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    enabled = !state.saving && state.speech !is NicknameSpeech.Review && !state.recording &&
                        state.replacementConfirmed != false
                ) { Text(stringResource(if (state.saving) R.string.saving else R.string.btn_save)) }
            }
        }
    }
}

@Composable
private fun ContactForm(
    modifier: Modifier = Modifier,
    state: EditorState.Editing,
    change: (ContactDraft) -> Unit
) {
    val draft = state.draft
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.contact_help), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.contact_storage_notice), style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(
            draft.exactName, { change(draft.copy(exactName = it)) }, Modifier.fillMaxWidth(),
            singleLine = true, enabled = !state.saving, isError = state.error == R.string.err_exact_name_required,
            label = { Text(stringResource(R.string.hint_exact_name)) }
        )
        OutlinedTextField(
            draft.spokenName, { change(draft.copy(spokenName = it)) }, Modifier.fillMaxWidth(),
            singleLine = true, enabled = !state.saving, label = { Text(stringResource(R.string.hint_spoken_name)) }
        )
        OutlinedTextField(
            draft.hindi, { change(draft.copy(hindi = it)) }, Modifier.fillMaxWidth(),
            singleLine = true, enabled = !state.saving, label = { Text(stringResource(R.string.hint_hindi_pron)) }
        )
        OutlinedTextField(
            draft.bengali, { change(draft.copy(bengali = it)) }, Modifier.fillMaxWidth(),
            singleLine = true, enabled = !state.saving, label = { Text(stringResource(R.string.hint_bengali_pron)) }
        )
        OutlinedTextField(
            draft.languageVariations, { change(draft.copy(languageVariations = it)) }, Modifier.fillMaxWidth(),
            singleLine = true, enabled = !state.saving, label = { Text(stringResource(R.string.hint_language_variations)) },
            supportingText = { Text(stringResource(R.string.pronunciation_help)) }
        )
        draft.reviewVariations?.let { reviewed ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                value = reviewed, enabled = !state.saving, role = Role.Checkbox,
                onValueChange = { change(draft.copy(reviewVariations = it)) }
            ), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(reviewed, onCheckedChange = null)
                Text(stringResource(R.string.review_pronunciations))
            }
        }
        OutlinedTextField(
            draft.whatsAppNumber, { change(draft.copy(whatsAppNumber = it)) }, Modifier.fillMaxWidth(),
            singleLine = true, enabled = !state.saving, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            isError = state.error == R.string.whatsapp_number_invalid || state.error == R.string.whatsapp_number_taken,
            label = { Text(stringResource(R.string.whatsapp_number_label)) },
            supportingText = { Text(stringResource(R.string.whatsapp_number_help)) }
        )
    }
}

@Composable
private fun NicknameForm(
    modifier: Modifier = Modifier,
    state: EditorState.Editing,
    change: (ContactDraft) -> Unit,
    add: (String) -> Unit,
    speak: ((Boolean) -> Unit)?,
    cancel: () -> Unit
) {
    val draft = state.draft
    val enabled = !state.saving && !state.recording && state.speech !is NicknameSpeech.Review
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(draft.exactName, style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(
            draft.relationship, { change(draft.copy(relationship = it)) }, Modifier.fillMaxWidth(),
            singleLine = true, enabled = enabled, label = { Text(stringResource(R.string.relationship_label)) }
        )
        Text(stringResource(R.string.nicknames), style = MaterialTheme.typography.titleLarge)
        draft.nicknames.forEach { nickname ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(nickname, Modifier.weight(1f))
                val removeLabel = stringResource(R.string.remove_named, nickname, draft.exactName)
                TextButton(enabled = enabled, modifier = Modifier.semantics { contentDescription = removeLabel },
                    onClick = { change(draft.copy(nicknames = draft.nicknames - nickname)) }) {
                    Text(stringResource(R.string.remove_nickname))
                }
            }
        }
        OutlinedTextField(
            draft.newNickname, { change(draft.copy(newNickname = it)) }, Modifier.fillMaxWidth(),
            singleLine = true, enabled = enabled, label = { Text(stringResource(R.string.nickname_label)) }
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(enabled = enabled, onClick = { add(draft.newNickname) }) {
                Text(stringResource(R.string.nickname_add))
            }
            if (speak != null) {
                OutlinedButton(enabled = enabled, onClick = { speak(false) }) { Text(stringResource(R.string.nickname_speak)) }
                TextButton(enabled = enabled && draft.nicknames.isNotEmpty(), onClick = { speak(true) }) {
                    Text(stringResource(R.string.nickname_test))
                }
            }
        }
        when (val pending = state.speech) {
            is NicknameSpeech.Active -> {
                Text(stringResource(when (pending) {
                    NicknameSpeech.Starting -> R.string.ui_loading
                    NicknameSpeech.Listening -> R.string.voice_state_listening
                    NicknameSpeech.Transcribing -> R.string.transcribing
                }), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                TextButton(onClick = cancel) { Text(stringResource(R.string.voice_stop_label)) }
            }
            is NicknameSpeech.Test -> Text(
                stringResource(if (pending.match) R.string.nickname_match else R.string.nickname_no_match, pending.text),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
            is NicknameSpeech.Review -> AlertDialog(
                onDismissRequest = cancel,
                title = { Text(stringResource(R.string.nickname_add)) }, text = { ContactReviewText(pending.text) },
                confirmButton = { Button(onClick = { add(pending.text) }) { Text(stringResource(R.string.btn_yes)) } },
                dismissButton = { TextButton(onClick = cancel) { Text(stringResource(R.string.btn_cancel)) } }
            )
            null -> Unit
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ContactEditorPreview() {
    SaathTheme {
        EditorScreen(state = EditorState.Editing(ContactDraft()), title = R.string.dialog_title_add,
            back = {}, retry = {}, save = {}) { ContactForm(state = it, change = {}) }
    }
}

@Preview(showBackground = true)
@Composable
private fun NicknameEditorPreview() {
    SaathTheme {
        val draft = ContactDraft(exactName = "Maya", nicknames = listOf("Ma"))
        EditorScreen(state = EditorState.Editing(draft), title = R.string.btn_teach,
            back = {}, retry = {}, save = {}) {
            NicknameForm(state = it, change = {}, add = {}, speak = {}, cancel = {})
        }
    }
}
