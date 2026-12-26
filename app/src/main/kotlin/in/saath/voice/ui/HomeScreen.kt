package `in`.saath.voice.ui

import `in`.saath.voice.R
import `in`.saath.voice.domain.command.CommandType
import `in`.saath.voice.language.Language
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
internal fun HomeScreen(
    state: HomeState, event: (HomeEvent) -> Unit,
    modifier: Modifier = Modifier, inputLevel: () -> Float = { 0f }
) {
    val panel = state.voice
    val active = panel != null && !panel.finished && panel !is VoicePanel.Question
    val stop = { event(HomeEvent.Stop) }
    BackHandler(active, onBack = stop)
    // Fade the outgoing listening or processing state itself. Returning to idle
    // under the transparent review window would briefly flash the microphone.
    AnimatedContent(
        targetState = state.takeIf { active || (panel == null && it.selectedPerson == null && it.photoPreview == null) },
        modifier = modifier.fillMaxSize(),
        contentKey = { it != null },
        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(130)) },
        label = "Home to review"
    ) { visible ->
        if (visible != null) HomeControls(visible, event, inputLevel)
        else Spacer(Modifier.fillMaxSize())
    }

    if (panel != null && !active) VoiceInteractionPanel(panel = panel, inputLevel = inputLevel, event = event)
    val detail = state.selectedPerson?.let { state.contactHints[it.id]?.label(LocalResources.current) }
    state.selectedPerson?.takeIf { panel == null && state.photoPreview == null }?.let { person ->
        TouchActionPanel(
            person = person, detail = detail,
            onAction = { action ->
                event(if (action == CommandType.CHOOSE_PHOTO) HomeEvent.TouchSelectPhoto(person)
                    else HomeEvent.TouchSelectAction(person, action))
            },
            onCancel = { event(HomeEvent.TouchCancel) },
            onLanguage = { event(HomeEvent.Language) }
        )
    }
    state.photoPreview?.let { preview ->
        PhotoPreviewDialog(
            person = preview.person, detail = detail, uri = preview.uri, error = preview.error,
            onChangePhoto = { event(HomeEvent.PhotoChanged) },
            onChangePerson = { event(HomeEvent.PhotoPersonChanged) },
            onContinue = { event(HomeEvent.PhotoShare(preview)) },
            onCancel = { event(HomeEvent.PhotoCancel) }
        )
    }
}

@Composable
private fun HomeControls(state: HomeState, event: (HomeEvent) -> Unit, inputLevel: () -> Float) {
    val panel = state.voice
    val active = panel != null
    val stop = { event(HomeEvent.Stop) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxHeight < 440.dp
        val diameter = if (compact) 108.dp else (maxWidth * .37f).coerceIn(132.dp, 164.dp)
        val rail = if (compact) 76.dp else 104.dp
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(Modifier.fillMaxWidth().heightIn(min = rail), contentAlignment = Alignment.Center) {
                TopHeader(state.language, event)
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                val statusHeight = if (compact) 28.dp else 56.dp
                Spacer(Modifier.height(statusHeight))
                VoiceMic(active, panel == VoicePanel.Listening, diameter, inputLevel) { event(HomeEvent.Speak) }
                Box(Modifier.heightIn(min = statusHeight), contentAlignment = Alignment.Center) {
                    VoiceStatus(panel, state, event)
                }
            }
            Column(Modifier.fillMaxWidth().heightIn(min = rail).padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                if (active) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (panel != VoicePanel.Acting) {
                            TextButton(onClick = { event(HomeEvent.Find) },
                                modifier = Modifier.weight(1f, fill = false).heightIn(min = 52.dp)) {
                                HomeGlyph(HomeAction.Contacts)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.btn_find_contact))
                            }
                        }
                        TextButton(onClick = stop, modifier = Modifier.heightIn(min = 52.dp).pressFeedback()) {
                            Text(stringResource(R.string.voice_stop_label), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                } else {
                    ContactsDock(state.directory, event)
                }
            }
        }
    }
}

@Composable
private fun VoiceStatus(panel: VoicePanel?, state: HomeState, event: (HomeEvent) -> Unit) {
    val message = when (panel) {
        VoicePanel.Listening -> R.string.voice_state_listening
        VoicePanel.Loading -> R.string.ui_loading
        VoicePanel.Acting -> R.string.voice_state_performing_action
        VoicePanel.Transcribing, is VoicePanel.Understanding -> R.string.transcribing
        else -> null
    }
    if (message != null) {
        val hint = stringResource(R.string.listening_hint)
        Text(stringResource(message), Modifier.semantics {
            liveRegion = LiveRegionMode.Polite
            if (panel == VoicePanel.Listening) stateDescription = hint
        }, color = if (panel == VoicePanel.Listening) SaathInk.deepGreen else SaathInk.subtle,
            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
    } else if (!state.backend.speechReady) {
        TextButton(onClick = { event(HomeEvent.Settings) }) { Text(
            stringResource(R.string.home_paused), color = SaathInk.subtle, style = MaterialTheme.typography.bodyMedium
        ) }
    } else if (state.directory == HomeDirectory.Failed) {
        Text(stringResource(R.string.load_failed), color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun TopHeader(language: Language, event: (HomeEvent) -> Unit) {
    val label = stringResource(language.label)
    val description = stringResource(R.string.btn_language)
    Row(Modifier.fillMaxWidth().padding(start = 28.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { Brand() }
        TextButton(
            onClick = { event(HomeEvent.Language) },
            modifier = Modifier.widthIn(max = 166.dp).heightIn(min = 48.dp).semantics {
                contentDescription = description
                stateDescription = label
            }
        ) {
            Text(label, Modifier.weight(1f, fill = false))
            Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(19.dp))
        }
        IconButton(onClick = { event(HomeEvent.Settings) }, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Outlined.Settings, stringResource(R.string.btn_settings), Modifier.size(24.dp))
        }
    }
}

@Composable
private fun ContactsDock(directory: HomeDirectory, event: (HomeEvent) -> Unit) {
    val status = when (directory) {
        HomeDirectory.Loading -> stringResource(R.string.ui_loading)
        HomeDirectory.Empty -> stringResource(R.string.msg_no_contacts)
        else -> null
    }
    Row(Modifier.clip(CircleShape).background(SaathInk.mist), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f, fill = false).heightIn(min = 56.dp)
                .semantics { if (status != null) stateDescription = status }
                .clickable(role = Role.Button) { event(HomeEvent.Find) }
                .padding(start = 22.dp, end = 18.dp, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            HomeGlyph(HomeAction.Contacts)
            Text(stringResource(R.string.btn_find_contact), style = MaterialTheme.typography.labelLarge)
        }
        VerticalDivider(Modifier.height(20.dp), color = SaathInk.nearBlack.copy(alpha = .16f))
        IconButton(onClick = { event(HomeEvent.Add) }, modifier = Modifier.size(56.dp)) {
            Icon(Icons.Default.Add, stringResource(R.string.btn_add_person), Modifier.size(24.dp))
        }
    }
}
