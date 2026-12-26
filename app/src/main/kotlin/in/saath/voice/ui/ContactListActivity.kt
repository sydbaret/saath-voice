package `in`.saath.voice.ui

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.clickable
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.animation.core.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.saath.voice.R
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.interaction.canInteract
import `in`.saath.voice.accessibility.WhatsAppNavigationFSM.Companion.PACKAGE_NAME
import `in`.saath.voice.adapter.ContactHint
import `in`.saath.voice.adapter.contactHints
import `in`.saath.voice.adapter.identifyingDetail
import androidx.compose.ui.platform.LocalResources
import org.koin.androidx.viewmodel.ext.android.viewModel

class ContactListActivity : AppCompatActivity() {
    companion object {
        const val PICK_CONTACT = "pickContact"
        const val CHANGE_RECIPIENT = "changeRecipient"
        const val PERSON_ID = "personId"
    }

    private val model: ContactsViewModel by viewModel()
    private var reviewWhatsApp by mutableStateOf(false)
    private var unavailable by mutableStateOf(false)

    override fun onPause() {
        reviewWhatsApp = false
        super.onPause()
    }

    private fun launchWhatsApp() {
        if (!reviewWhatsApp || !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return
        reviewWhatsApp = false
        if (!canInteract()) return
        // This shortcut opens the app alone. Recipient links are issued exclusively
        // by the confirmed navigation path after revalidating the saved contact.
        try {
            val launch = packageManager.getLaunchIntentForPackage(PACKAGE_NAME)
            if (launch?.component?.packageName != PACKAGE_NAME) unavailable = true
            else startActivity(launch.setPackage(PACKAGE_NAME))
        } catch (_: android.content.ActivityNotFoundException) {
            unavailable = true
        } catch (_: SecurityException) {
            unavailable = true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render {
            val state by model.state.collectAsStateWithLifecycle()
            ContactsScreen(
                openWhatsApp = {
                    if (canInteract()) reviewWhatsApp = true
                },
                changingRecipient = intent.getBooleanExtra(CHANGE_RECIPIENT, false),
                pick = if (!intent.getBooleanExtra(PICK_CONTACT, false)) null else { person ->
                    setResult(RESULT_OK, Intent().putExtra(PERSON_ID, person.id))
                    finish()
                },
                state = state, back = ::finish, retry = model::load, search = model::search,
                requestRemoval = model::requestRemoval, confirmRemoval = model::confirmRemoval,
                recover = model::recover, repair = { key ->
                    startActivity(Intent(this, ContactSetupActivity::class.java)
                        .putExtra(ContactEditorViewModel.REPAIR_KEY, key))
                },
                edit = { contact ->
                    val intent = Intent(this, ContactSetupActivity::class.java)
                    if (contact != null) intent.putExtra(TeachAnotherNameActivity.EXTRA_CONTACT_ID, contact.id)
                    startActivity(intent)
                },
                teach = {
                    startActivity(Intent(this, TeachAnotherNameActivity::class.java)
                        .putExtra(TeachAnotherNameActivity.EXTRA_CONTACT_ID, it.id))
                }
            )
            if (reviewWhatsApp) {
                DecisionDialog(R.string.open_whatsapp_only, R.string.open_whatsapp,
                    dismiss = { reviewWhatsApp = false }, confirm = ::launchWhatsApp) {}
            }
            if (unavailable) {
                ReviewScreen({ unavailable = false }) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.nav_unavailable), textAlign = TextAlign.Center)
                    }
                    PrimaryAction(stringResource(R.string.ui_close), { unavailable = false })
                }
            }
        }
    }
}

@Composable
internal fun ContactsScreen(
    modifier: Modifier = Modifier,
    state: ContactsState,
    back: () -> Unit,
    retry: () -> Unit,
    recover: () -> Unit,
    repair: (String) -> Unit,
    search: (String) -> Unit,
    edit: (Contact?) -> Unit,
    teach: (Contact) -> Unit,
    requestRemoval: (Removal?) -> Unit,
    confirmRemoval: () -> Unit,
    openWhatsApp: (() -> Unit)? = null,
    changingRecipient: Boolean = false,
    pick: ((Contact) -> Unit)? = null
) {
    Column(modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PageHeader(Modifier.weight(1f), title = if (changingRecipient) R.string.pick_person else R.string.title_contact_list, back = back)
            if (state is ContactsState.Ready && state.contacts.isNotEmpty() && state.query.isBlank()) {
                RemovalMenu(
                    description = stringResource(R.string.directory_more),
                    label = stringResource(R.string.btn_clear_all),
                    remove = { requestRemoval(Removal.All) },
                    modifier = Modifier.padding(end = SaathSize.small)
                )
            }
        }
        when (state) {
            ContactsState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
            is ContactsState.Error -> Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(SaathSize.gutter),
                verticalArrangement = Arrangement.spacedBy(SaathSize.regular)
            ) {
                if (state.mayRecover) {
                    Text(stringResource(R.string.unreadable_import), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    PrimaryAction(stringResource(R.string.recover_import), recover)
                    TextButton(onClick = retry, modifier = Modifier.fillMaxWidth().heightIn(min = SaathSize.touch)) {
                        Text(stringResource(R.string.ui_retry))
                    }
                } else {
                    Notice(message = R.string.load_failed, retry = retry)
                }
            }
            is ContactsState.Ready -> {
                val focus = LocalFocusManager.current
                val hints = remember(state.contacts) { state.contacts.contactHints() }
                var openId by rememberSaveable(state.query) { mutableStateOf<String?>(null) }
                var showRepairs by rememberSaveable { mutableStateOf(state.contacts.isEmpty()) }
                LazyColumn(
                    Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = if (state.contacts.isEmpty() && state.repairs.isEmpty()) {
                        Arrangement.Center
                    } else Arrangement.Top,
                    contentPadding = PaddingValues(horizontal = SaathSize.small, vertical = SaathSize.medium)
                ) {
                    if (state.contacts.isEmpty()) {
                        item {
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = SaathSize.medium, vertical = SaathSize.section),
                                verticalArrangement = Arrangement.spacedBy(SaathSize.regular),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                HomeGlyph(HomeAction.Contacts, Modifier.size(SaathSize.touch))
                                Text(stringResource(R.string.msg_no_contacts), textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.titleMedium)
                                PrimaryAction(stringResource(R.string.btn_add_person), { edit(null) })
                            }
                        }
                    } else {
                        item {
                            DirectorySearch(state.query, search)
                            TextButton(
                                onClick = { edit(null) },
                                modifier = Modifier.padding(vertical = SaathSize.small)
                                    .heightIn(min = SaathSize.touch).pressFeedback(),
                                contentPadding = PaddingValues(horizontal = SaathSize.regular)
                            ) {
                                HomeGlyph(HomeAction.Add, Modifier.size(28.dp))
                                Spacer(Modifier.width(SaathSize.regular))
                                Text(stringResource(R.string.btn_add_person), style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                    if (state.repairs.isNotEmpty() && state.query.isBlank()) {
                        item {
                            DisclosureHeader(showRepairs, { showRepairs = !showRepairs }) {
                                Text(stringResource(R.string.review_import), Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        if (showRepairs) {
                            itemsIndexed(state.repairs) { index, entry ->
                                TextButton(onClick = { repair(entry.key) },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = SaathSize.touch)) {
                                    Text(stringResource(R.string.review_record, index + 1))
                                }
                            }
                        }
                    }
                    if (state.query.isNotBlank() && state.filtered.isEmpty()) {
                        item {
                            Text(stringResource(R.string.no_match),
                                Modifier.padding(SaathSize.medium).semantics { liveRegion = LiveRegionMode.Polite })
                        }
                    }
                    items(state.filtered, key = { it.id }) { contact ->
                        val expanded = openId == contact.id
                        ContactRow(
                            contact, expanded, hint = hints[contact.id], pick = pick,
                            toggle = {
                                focus.clearFocus()
                                openId = if (expanded) null else contact.id
                            },
                            edit = { openId = null; edit(contact) },
                            teach = { openId = null; teach(contact) },
                            delete = { openId = null; requestRemoval(Removal.Person(contact)) }
                        )
                    }
                }
                if (openWhatsApp != null && !changingRecipient && state.query.isBlank()) {
                    TextButton(onClick = openWhatsApp,
                        modifier = Modifier.fillMaxWidth().padding(vertical = SaathSize.small).heightIn(min = 52.dp)) {
                        Text(stringResource(R.string.open_whatsapp), color = SaathInk.subtle)
                    }
                }
                state.pending?.let { removal ->
                    RemovalDialog(removal, state, { requestRemoval(null) }, confirmRemoval)
                }
            }
        }
    }
}

@Composable
private fun DirectorySearch(query: String, search: (String) -> Unit) {
    val focus = LocalFocusManager.current
    SaathField(
        value = query, onValueChange = search, label = R.string.search_hint,
        modifier = Modifier.padding(horizontal = SaathSize.regular),
        leadingIcon = { Icon(Icons.Default.Search, null) },
        trailingIcon = if (query.isEmpty()) null else {
            {
                IconButton(modifier = Modifier.size(SaathSize.touch), onClick = { search("") }) {
                    Icon(Icons.Default.Close, stringResource(R.string.directory_clear_search))
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() })
    )
}

@Composable
private fun ContactRow(
    contact: Contact, expanded: Boolean, hint: ContactHint?, pick: ((Contact) -> Unit)?, toggle: () -> Unit,
    edit: () -> Unit, teach: () -> Unit, delete: () -> Unit
) {
    val name = contact.exactName
    val state = stringResource(if (expanded) R.string.section_open else R.string.section_closed)
    val editLabel = stringResource(R.string.edit_person, name)
    val teachLabel = stringResource(R.string.teach_person, name)
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, tween(180), label = "Details")
    Column(Modifier.fillMaxWidth().animateContentSize(tween(180))) {
        Row(
            Modifier.fillMaxWidth()
                .semantics { if (pick == null) stateDescription = state }
                .clickable(role = Role.Button) { if (pick != null) pick(contact) else toggle() }
                .padding(vertical = 14.dp).padding(start = SaathSize.regular, end = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PersonAvatar(name, portrait = contact.portrait)
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleLarge,
                    maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
                contact.whatsAppNumber?.let {
                    val suffix = it.takeLast(4)
                    val full = hint?.fullNumber == true
                    val description = if (full) it else stringResource(R.string.whatsapp_number_ending, suffix)
                    Text(if (full) it else stringResource(R.string.directory_suffix, suffix),
                        Modifier.clearAndSetSemantics { contentDescription = description },
                        style = MaterialTheme.typography.bodyMedium, color = SaathInk.subtle)
                }
                if (contact.whatsAppNumber == null && hint != null) {
                    Text(hint.label(LocalResources.current), style = MaterialTheme.typography.bodyMedium, color = SaathInk.subtle)
                }
            }
            if (pick != null) {
                IconButton(onClick = toggle, modifier = Modifier.size(48.dp).semantics { stateDescription = state }) {
                    Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.contact_details, name),
                        Modifier.rotate(rotation), tint = SaathInk.subtle)
                }
            } else {
                Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(48.dp).padding(12.dp).rotate(rotation),
                    tint = SaathInk.subtle)
            }
        }
        if (expanded) {
            Column(Modifier.fillMaxWidth().padding(horizontal = SaathSize.regular),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Detail(R.string.editor_relationship, contact.relationships)
                Detail(R.string.nicknames, contact.nicknamesList.joinToString(", "))
                Detail(R.string.hint_spoken_name, contact.spokenName)
                Detail(R.string.hint_hindi_pron, contact.hindiPronunciation)
                Detail(R.string.hint_bengali_pron, contact.bengaliPronunciation)
                Detail(R.string.hint_language_variations, contact.pronunciations.joinToString(", "))
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = edit, modifier = Modifier.heightIn(min = 48.dp)
                        .semantics { contentDescription = editLabel }) {
                        Icon(Icons.Default.Edit, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.btn_edit))
                    }
                    TextButton(onClick = teach, modifier = Modifier.heightIn(min = 48.dp)
                        .semantics { contentDescription = teachLabel }) { Text(stringResource(R.string.btn_teach)) }
                    RemovalMenu(
                        description = stringResource(R.string.directory_more_person, name),
                        label = stringResource(R.string.btn_delete), remove = delete,
                        actionDescription = stringResource(R.string.delete_person, name)
                    )
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun Detail(label: Int, value: String) {
    if (value.isBlank()) return
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Text(stringResource(label), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value)
    }
}

@Composable
private fun RemovalMenu(
    description: String, label: String, remove: () -> Unit,
    modifier: Modifier = Modifier, actionDescription: String? = null
) {
    var open by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    Box(modifier) {
        IconButton(modifier = Modifier.size(SaathSize.touch), onClick = { focus.clearFocus(); open = true }) {
            Icon(Icons.Default.MoreVert, description)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                modifier = Modifier.heightIn(min = SaathSize.touch).semantics {
                    if (actionDescription != null) contentDescription = actionDescription
                },
                text = { Text(label, color = MaterialTheme.colorScheme.error) },
                leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                onClick = { open = false; remove() }
            )
        }
    }
}

@Composable
private fun RemovalDialog(removal: Removal, state: ContactsState.Ready, cancel: () -> Unit, confirm: () -> Unit) {
    val person = (removal as? Removal.Person)?.contact
    DecisionDialog(
        title = if (person == null) R.string.dialog_title_clear else R.string.dialog_title_delete,
        action = R.string.btn_delete, dismiss = cancel, confirm = confirm, enabled = !state.deleting, destructive = true
    ) {
        if (person == null) {
            Text(stringResource(R.string.msg_confirm_clear))
            if (state.repairs.isNotEmpty()) Text(stringResource(R.string.directory_repairs_kept))
        } else {
            Text(stringResource(R.string.msg_confirm_delete, person.exactName))
            person.whatsAppNumber?.let {
                val hint = state.contacts.contactHints()[person.id]
                Text(if (hint?.fullNumber == true) it else stringResource(R.string.whatsapp_number_ending, it.takeLast(4)))
            }
            person.identifyingDetail()?.let { Text(it) }
        }
        if (state.deleteFailed) {
            Text(stringResource(R.string.delete_failed), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.error)
        }
    }
}

@Preview(showBackground = true, locale = "bn", widthDp = 320, heightDp = 640)
@Composable
private fun ContactsPreview() {
    val people = listOf(Contact("মায়া", relationships = "মা"), Contact("মায়া", nicknamesList = listOf("মিমি")))
    SaathTheme {
        ContactsScreen(
            state = ContactsState.Ready(people), back = {}, retry = {}, search = {}, edit = {},
            teach = {}, requestRemoval = {}, confirmRemoval = {}, repair = {}, recover = {}
        )
    }
}
