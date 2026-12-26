package `in`.saath.voice.ui

import `in`.saath.voice.R
import `in`.saath.voice.domain.interaction.canInteract
import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
                ContactForm(
                    state = editing, change = model::change, add = model::addNickname,
                    review = model::reviewNumber, replace = model::confirmDocumentReplacement
                )
            }
        }
    }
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
                    state = editing, change = model::change,
                    add = { if (model.state.value === editing) model.addNickname(it) },
                    speak = {
                        if (resumed && canInteract() && model.state.value === editing && model.requestSpeech(test = it)) {
                            microphone.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    cancel = model::cancelSpeech,
                    permissions = {
                        if (resumed && canInteract() && model.state.value === editing) {
                            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
                        }
                    }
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
internal fun EditorScreen(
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
                if (state.recording) return@Page
                if (state.error == R.string.save_failed) EditorError(R.string.save_failed)
                val focus = LocalFocusManager.current
                PrimaryAction(
                    label = stringResource(if (state.saving) R.string.saving else R.string.btn_save),
                    onClick = { focus.clearFocus(); save() },
                    enabled = state.editable && state.replacementConfirmed != false
                )
            }
        }
    }
}

private val EditorState.Editing.editable get() =
    !saving && !recording && speech !is NicknameSpeech.Review && numberToReview == null

@Composable
internal fun ContactForm(
    modifier: Modifier = Modifier,
    state: EditorState.Editing,
    change: (ContactDraft) -> Unit,
    add: (String) -> Unit,
    review: (EditorState.Editing, Boolean) -> Unit,
    replace: (Boolean) -> Unit
) {
    val draft = state.draft
    var pronunciation by rememberSaveable { mutableStateOf(draft.reviewVariations == false) }
    var aliases by rememberSaveable { mutableStateOf(draft.newNickname.isNotEmpty()) }
    var privacy by rememberSaveable { mutableStateOf(false) }
    var nameFocused by remember { mutableStateOf(false) }
    var phoneFocused by remember { mutableStateOf(false) }
    // A conflict can come from any taught term. Show the candidate fields without
    // attributing it to a particular one or duplicating the directory's validation.
    LaunchedEffect(state.error) {
        when (state.error) {
            R.string.review_required -> pronunciation = true
            R.string.nickname_required -> aliases = true
            R.string.nickname_conflict -> {
                if (listOf(draft.spokenName, draft.hindi, draft.bengali, draft.languageVariations)
                        .any { it.isNotEmpty() }) pronunciation = true
                if (draft.newNickname.isNotEmpty() || draft.nicknames.isNotEmpty()) aliases = true
            }
        }
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SaathSize.medium)) {
        state.repairSource?.let { source ->
            Text(stringResource(R.string.repair_instructions))
            SelectionContainer { Text(source, style = MaterialTheme.typography.bodyMedium) }
        }
        if (state.error == R.string.nickname_conflict) EditorError(R.string.nickname_conflict)
        EditorField(
            label = R.string.hint_exact_name, value = draft.exactName, enabled = state.editable,
            modifier = Modifier.onFocusChanged { nameFocused = it.isFocused },
            next = true, invalid = state.error == R.string.err_exact_name_required
        ) { change(draft.copy(exactName = it)) }
        if (state.error == R.string.err_exact_name_required) EditorError(state.error)
        else if (nameFocused) EditorHelp(R.string.contact_help)

        val phoneError = state.error?.takeIf {
            it == R.string.whatsapp_number_invalid || it == R.string.whatsapp_number_taken
        }
        EditorField(
            label = R.string.whatsapp_number_label, value = draft.whatsAppNumber, enabled = state.editable,
            modifier = Modifier.onFocusChanged { phoneFocused = it.isFocused },
            phone = true, invalid = phoneError != null
        ) { change(draft.copy(whatsAppNumber = it)) }
        if (phoneError != null) EditorError(phoneError)
        else if (phoneFocused || draft.whatsAppNumber.isNotEmpty()) EditorHelp(R.string.whatsapp_number_help)

        Disclosure(stringResource(R.string.editor_pronunciation), pronunciation, { pronunciation = !pronunciation }) {
            EditorField(R.string.hint_spoken_name, draft.spokenName, state.editable, next = true) {
                change(draft.copy(spokenName = it))
            }
            EditorField(R.string.hint_hindi_pron, draft.hindi, state.editable, next = true) {
                change(draft.copy(hindi = it))
            }
            EditorField(R.string.hint_bengali_pron, draft.bengali, state.editable, next = true) {
                change(draft.copy(bengali = it))
            }
            EditorField(R.string.hint_language_variations, draft.languageVariations, state.editable) {
                change(draft.copy(languageVariations = it))
            }
            EditorHelp(R.string.pronunciation_help)
            if (state.error == R.string.review_required) EditorError(state.error)
            draft.reviewVariations?.let { reviewed ->
                ReviewCheck(R.string.review_pronunciations, reviewed, state.editable) {
                    change(draft.copy(reviewVariations = it))
                }
            }
        }
        Relationship(state, change)
        Disclosure(stringResource(R.string.nicknames), aliases, { aliases = !aliases }) {
            NicknameFields(state, change, add)
        }
        Disclosure(stringResource(R.string.editor_privacy), privacy, { privacy = !privacy }) {
            EditorHelp(R.string.contact_storage_notice)
        }
        state.replacementConfirmed?.let { confirmed ->
            ReviewCheck(R.string.replace_import_document, confirmed, state.editable, replace)
        }
    }

    state.numberToReview?.let { number ->
        val remove = draft.whatsAppNumber.isEmpty()
        val message = if (remove) R.string.whatsapp_number_remove else R.string.whatsapp_number_confirm
        DecisionDialog(
            title = R.string.whatsapp_number_review,
            action = if (remove) R.string.whatsapp_number_unlink else R.string.whatsapp_number_save,
            destructive = remove, confirm = { review(state, true) }, dismiss = { review(state, false) }
        ) {
            Text(stringResource(message, draft.exactName.trim(), number))
        }
    }
}

@Composable
private fun Relationship(state: EditorState.Editing, change: (ContactDraft) -> Unit) {
    val draft = state.draft
    var expanded by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.error) {
        if (state.error == R.string.nickname_conflict && draft.relationship.isNotEmpty()) expanded = true
    }
    Disclosure(stringResource(R.string.editor_relationship), expanded, { expanded = !expanded }) {
        EditorField(R.string.relationship_label, draft.relationship, state.editable) {
            change(draft.copy(relationship = it))
        }
    }
}

@Composable
internal fun NicknameForm(
    modifier: Modifier = Modifier,
    state: EditorState.Editing,
    change: (ContactDraft) -> Unit,
    add: (String) -> Unit,
    speak: (Boolean) -> Unit,
    cancel: () -> Unit,
    permissions: () -> Unit = {}
) {
    val draft = state.draft
    val pending = state.speech
    if (pending is NicknameSpeech.Active) {
        NicknameListening(pending, cancel)
        return
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SaathSize.regular)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SaathSize.medium)) {
            PersonAvatar(draft.exactName)
            Text(draft.exactName, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        }
        when (val error = state.error) {
            R.string.widget_permission_missing, R.string.str_microphone_required -> {
                EditorError(R.string.permission_recovery)
                TextButton(onClick = permissions, modifier = Modifier.heightIn(min = SaathSize.touch)) {
                    Text(stringResource(R.string.btn_settings))
                }
            }
            null, R.string.nickname_required, R.string.save_failed -> Unit
            else -> EditorError(error)
        }
        if (pending is NicknameSpeech.Test) {
            Text(
                stringResource(if (pending.match) R.string.nickname_match else R.string.nickname_no_match, pending.text),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = if (pending.match) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
            )
        }
        NicknameFields(state, change, add, speak)
        Relationship(state, change)
        if (pending is NicknameSpeech.Review) {
            DecisionDialog(
                title = R.string.voice_state_understanding, action = R.string.nickname_add,
                confirm = { add(pending.text) }, dismiss = cancel
            ) { Text(stringResource(R.string.editor_review_nickname, pending.text, draft.exactName)) }
        }
    }
}

@Composable
private fun NicknameFields(
    state: EditorState.Editing,
    change: (ContactDraft) -> Unit,
    add: (String) -> Unit,
    speak: ((Boolean) -> Unit)? = null
) {
    val draft = state.draft
    val focus = LocalFocusManager.current
    val enabled = state.editable
    EditorField(R.string.nickname_label, draft.newNickname, enabled, invalid = state.error == R.string.nickname_required) {
        change(draft.copy(newNickname = it))
    }
    if (state.error == R.string.nickname_required) EditorError(state.error)
    val button = Modifier.heightIn(min = SaathSize.touch)
    val canAdd = enabled && draft.newNickname.isNotBlank()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(SaathSize.small)) {
        FilledTonalButton(
            enabled = canAdd, modifier = if (canAdd) button.pressFeedback() else button,
            onClick = { focus.clearFocus(); add(draft.newNickname) }
        ) { Text(stringResource(R.string.nickname_add)) }
        if (speak != null) {
            TextButton(
                enabled = enabled, modifier = if (enabled) button.pressFeedback() else button,
                onClick = { focus.clearFocus(); speak(false) }
            ) {
                HomeGlyph(HomeAction.Speak, Modifier.size(SaathSize.icon))
                Spacer(Modifier.width(SaathSize.small))
                Text(stringResource(R.string.nickname_speak))
            }
        }
    }
    var removing by remember(draft) { mutableStateOf<String?>(null) }
    draft.nicknames.forEach { nickname ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(nickname, Modifier.weight(1f))
            val label = stringResource(R.string.remove_named, nickname, draft.exactName)
            TextButton(
                enabled = enabled, onClick = { removing = nickname },
                modifier = Modifier.heightIn(min = SaathSize.touch).pressFeedback().semantics { contentDescription = label }
            ) { Text(stringResource(R.string.remove_nickname)) }
        }
    }
    removing?.let { nickname ->
        DecisionDialog(
            title = R.string.nicknames, action = R.string.remove_nickname, destructive = true,
            confirm = { removing = null; change(draft.copy(nicknames = draft.nicknames - nickname)) },
            dismiss = { removing = null }
        ) { Text(stringResource(R.string.editor_remove_nickname, nickname, draft.exactName)) }
    }
    if (speak != null && draft.nicknames.isNotEmpty()) {
        TextButton(
            enabled = enabled, modifier = if (enabled) button.pressFeedback() else button,
            onClick = { focus.clearFocus(); speak(true) }
        ) { Text(stringResource(R.string.nickname_test)) }
    }
}

@Composable
private fun NicknameListening(pending: NicknameSpeech.Active, cancel: () -> Unit) {
    val target = remember { BringIntoViewRequester() }
    Column(
        Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SaathSize.regular)
    ) {
        if (pending == NicknameSpeech.Listening) ListeningCue()
        else LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(
            stringResource(when (pending) {
                NicknameSpeech.Starting -> R.string.ui_loading
                NicknameSpeech.Listening -> R.string.voice_state_listening
                NicknameSpeech.Transcribing -> R.string.transcribing
            }),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleLarge
        )
        PrimaryAction(stringResource(R.string.voice_stop_label), cancel, Modifier.bringIntoViewRequester(target))
    }
    LaunchedEffect(pending) { target.bringIntoView() }
}

@Composable
private fun EditorField(
    label: Int,
    value: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    invalid: Boolean = false,
    phone: Boolean = false,
    next: Boolean = false,
    update: (String) -> Unit
) {
    SaathField(
        value, update, label, modifier, enabled = enabled, isError = invalid,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (phone) KeyboardType.Phone else KeyboardType.Text,
            imeAction = if (next) ImeAction.Next else ImeAction.Done
        )
    )
}

@Composable
private fun EditorHelp(message: Int) {
    Text(stringResource(message), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun EditorError(message: Int) {
    val target = remember { BringIntoViewRequester() }
    Text(
        stringResource(message), Modifier.bringIntoViewRequester(target).semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error
    )
    LaunchedEffect(message) { target.bringIntoView() }
}

@Composable
private fun ReviewCheck(label: Int, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = SaathSize.touch).pressFeedback().toggleable(
            value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange
        ),
        horizontalArrangement = Arrangement.spacedBy(SaathSize.medium),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked, enabled = enabled, onCheckedChange = null)
        Text(stringResource(label), Modifier.weight(1f))
    }
}

@Preview(showBackground = true)
@Composable
private fun ContactEditorPreview() {
    SaathTheme {
        EditorScreen(state = EditorState.Editing(ContactDraft()), title = R.string.dialog_title_add,
            back = {}, retry = {}, save = {}) {
            ContactForm(state = it, change = {}, add = {}, review = { _, _ -> }, replace = {})
        }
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
