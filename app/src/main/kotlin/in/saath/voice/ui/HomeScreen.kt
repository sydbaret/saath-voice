package `in`.saath.voice.ui
import `in`.saath.voice.R
import `in`.saath.voice.backend.BackendState
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.command.CommandType
import `in`.saath.voice.language.Language
import `in`.saath.voice.ui.VoiceMic
import `in`.saath.voice.ui.PhotoPreviewDialog
import `in`.saath.voice.ui.TouchActionPanel
import `in`.saath.voice.ui.VoiceInteractionPanel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import `in`.saath.voice.ui.VoicePanel
import `in`.saath.voice.ui.SaathSize
import `in`.saath.voice.ui.SaathWordmark
import `in`.saath.voice.ui.HomeDirectory

internal enum class HomeAction(val label: Int, val event: HomeEvent) {
    Speak(R.string.home_speak, HomeEvent.Speak),
    Contacts(R.string.btn_find_contact, HomeEvent.Find),
    Add(R.string.home_add, HomeEvent.Add)
}

@Composable
internal fun HomeScreen(state: HomeState, event: (HomeEvent) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxSize()) {
        // Top header: wordmark, language, settings
        TopHeader(state.language, event)

        // Voice panel (dialog) floats above everything
        state.voice?.let {
            VoiceInteractionPanel(panel = it, event = event)
        }

        // Center: microphone
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            VoiceMic(
                isActive = when (state.voice) {
                    is VoicePanel.Listening,
                    is VoicePanel.Transcribing,
                    is VoicePanel.Acting,
                    is VoicePanel.Understanding -> true
                    else -> false
                },
                onTap = { event(HomeEvent.Speak) }
            )
        }

        // Bottom: contacts or empty state
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 48.dp)
                .verticalScroll(rememberScrollState())
        ) {
            when (state.directory) {
                HomeDirectory.Loading -> {
                    Text(
                        stringResource(R.string.ui_loading),
                        modifier = Modifier.align(Alignment.Center),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HomeDirectory.Empty -> {
                    Text(
                        stringResource(R.string.msg_no_contacts),
                        modifier = Modifier.align(Alignment.Center),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HomeDirectory.Saved -> {
                    if (state.contacts.isNotEmpty()) {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
                        ) {
                            items(state.contacts) { contact ->
                                Card(
                                    onClick = { event(HomeEvent.TouchSelectPerson(contact.id)) },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.medium
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
                                    ) {
                                        Box(
                                            modifier = Modifier.size(40.dp).clip(CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                contact.exactName.first().toString(),
                                                color = MaterialTheme.colorScheme.primary,
                                                style = MaterialTheme.typography.titleMedium
                                            )
                                        }
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                contact.exactName,
                                                style = MaterialTheme.typography.titleMedium
                                            )
                                            contact.whatsAppNumber?.let {
                                                Text(
                                                    it,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            stringResource(R.string.msg_no_contacts),
                            modifier = Modifier.align(Alignment.Center),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                HomeDirectory.Failed -> {
                    Text(
                        stringResource(R.string.load_failed),
                        modifier = Modifier.align(Alignment.Center),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        // Selected person action panel
        state.selectedPerson?.let { person ->
            TouchActionPanel(
                person = person,
                onAction = { action ->
                    if (action == CommandType.CHOOSE_PHOTO) {
                        event(HomeEvent.TouchSelectPhoto(person.id))
                    } else {
                        event(HomeEvent.TouchSelectAction(action))
                    }
                },
                onCancel = { event(HomeEvent.TouchCancel) },
                onLanguage = { event(HomeEvent.Language) }
            )
        }

        // Photo preview
        state.photoPreview?.let { preview ->
            PhotoPreviewDialog(
                person = preview.person,
                uri = preview.uri,
                onChangePhoto = { event(HomeEvent.PhotoCancel) },
                onChangePerson = { event(HomeEvent.PhotoCancel) },
                onContinue = { event(HomeEvent.PhotoShare) },
                onCancel = { event(HomeEvent.PhotoCancel) }
            )
        }
    }
}

@Composable
private fun TopHeader(language: Language, event: (HomeEvent) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .background(Color.White)
            .clip(MaterialTheme.shapes.medium),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            "saath",
            style = SaathWordmark,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
        ) {
            TextButton(
                onClick = { event(HomeEvent.Language) },
                modifier = Modifier.size(40.dp),
                shape = CircleShape
            ) {
                Text(
                    language.getDisplayName(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = { event(HomeEvent.Settings) },
                modifier = Modifier.size(40.dp),
                shape = CircleShape
            ) {
                Icon(Icons.Outlined.Settings, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
