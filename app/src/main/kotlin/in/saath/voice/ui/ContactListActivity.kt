package `in`.saath.voice.ui

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.saath.voice.R
import `in`.saath.voice.domain.Contact
import org.koin.androidx.viewmodel.ext.android.viewModel

class ContactListActivity : AppCompatActivity() {
    private val model: ContactsViewModel by viewModel()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render {
            val state by model.state.collectAsStateWithLifecycle()
            ContactsScreen(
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
        }
    }
}

@Composable
private fun ContactsScreen(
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
    confirmRemoval: () -> Unit
) {
    Column(modifier) {
        PageHeader(title = R.string.title_contact_list, back = back)
        when (state) {
            ContactsState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
            is ContactsState.Error -> Column(Modifier.padding(20.dp)) {
                Notice(message = R.string.load_failed, retry = retry)
                if (state.mayRecover) {
                    Text(stringResource(R.string.unreadable_import))
                    Button(onClick = recover) { Text(stringResource(R.string.recover_import)) }
                }
            }
            is ContactsState.Ready -> {
                val filtered = state.filtered
                LazyColumn(
                    Modifier.fillMaxWidth(), contentPadding = PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item {
                        Button(onClick = { edit(null) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Icon(Icons.Default.Add, null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.btn_add_person))
                        }
                    }
                    if (state.repairs.isNotEmpty()) {
                        item { Text(stringResource(R.string.review_import), style = MaterialTheme.typography.titleMedium) }
                        items(state.repairs.size) { index ->
                            val entry = state.repairs[index]
                            OutlinedButton(onClick = { repair(entry.key) }, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.review_record, index + 1))
                            }
                        }
                    }
                    if (state.contacts.isNotEmpty()) {
                        item {
                            OutlinedTextField(
                                value = state.query, onValueChange = search, singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                leadingIcon = { Icon(Icons.Default.Search, null) },
                                label = { Text(stringResource(R.string.search_hint)) }
                            )
                        }
                    }
                    if (filtered.isEmpty()) {
                        item {
                            Text(stringResource(if (state.contacts.isEmpty()) R.string.msg_no_contacts else R.string.no_match))
                        }
                    }
                    items(filtered, key = { it.id }) { contact ->
                        ContactCard(
                            contact = contact, edit = { edit(contact) }, teach = { teach(contact) },
                            delete = { requestRemoval(Removal.Person(contact)) }
                        )
                    }
                    if (state.contacts.isNotEmpty() && state.query.isBlank()) {
                        item {
                            TextButton(onClick = { requestRemoval(Removal.All) }) {
                                Text(stringResource(R.string.btn_clear_all), color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
                state.pending?.let { removal ->
                    val person = (removal as? Removal.Person)?.contact
                    AlertDialog(
                        onDismissRequest = { requestRemoval(null) },
                        title = {
                            Text(stringResource(if (person == null) R.string.dialog_title_clear else R.string.dialog_title_delete))
                        },
                        text = {
                            ContactReviewText(when {
                                state.deleteFailed -> stringResource(R.string.delete_failed)
                                person != null -> stringResource(R.string.msg_confirm_delete, person.exactName)
                                else -> stringResource(R.string.msg_confirm_clear)
                            })
                        },
                        confirmButton = {
                            Button(
                                onClick = confirmRemoval, enabled = !state.deleting,
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                            ) { Text(stringResource(R.string.btn_delete)) }
                        },
                        dismissButton = {
                            TextButton(onClick = { requestRemoval(null) }, enabled = !state.deleting) {
                                Text(stringResource(R.string.btn_cancel))
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ContactCard(
    modifier: Modifier = Modifier,
    contact: Contact,
    edit: () -> Unit,
    teach: () -> Unit,
    delete: () -> Unit
) {
    OutlinedCard(modifier.fillMaxWidth(), colors = CardDefaults.outlinedCardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    )) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(contact.exactName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            contact.whatsAppNumber?.let {
                Text(stringResource(R.string.whatsapp_number_ending, it.takeLast(4)),
                    style = MaterialTheme.typography.bodyMedium)
            }
            val details = with(contact) {
                (listOf(spokenName, hindiPronunciation, bengaliPronunciation, relationships) + nicknamesList + pronunciations)
                    .filter { it.isNotBlank() && it != exactName }.distinct()
            }
            if (details.isNotEmpty()) {
                Text(details.joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider()
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                val editLabel = stringResource(R.string.edit_person, contact.exactName)
                val teachLabel = stringResource(R.string.teach_person, contact.exactName)
                val deleteLabel = stringResource(R.string.delete_person, contact.exactName)
                TextButton(onClick = edit, modifier = Modifier.semantics { contentDescription = editLabel }) {
                    Text(stringResource(R.string.btn_edit))
                }
                TextButton(onClick = teach, modifier = Modifier.semantics { contentDescription = teachLabel }) {
                    Text(stringResource(R.string.btn_teach))
                }
                TextButton(onClick = delete, modifier = Modifier.semantics { contentDescription = deleteLabel }) {
                    Text(stringResource(R.string.btn_delete), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ContactsAndCardPreview() {
    val contact = Contact("Maya", "Maya", "माया", "মায়া", id = "one")
    SaathTheme {
        ContactsScreen(
            state = ContactsState.Ready(listOf(contact)), back = {}, retry = {}, search = {}, edit = {},
            teach = {}, requestRemoval = {}, confirmRemoval = {}, repair = {}, recover = {}
        )
    }
}
