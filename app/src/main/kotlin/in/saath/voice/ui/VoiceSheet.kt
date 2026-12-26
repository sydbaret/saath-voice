package `in`.saath.voice.ui

import `in`.saath.voice.R
import `in`.saath.voice.domain.command.CommandType
import `in`.saath.voice.domain.interaction.Recovery
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay

// Keep a modal input boundary while the previous screen fades away. A press started
// on the waveform or a contact must never be delivered to an approval control.
@Composable
internal fun ReviewScreen(dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false
    )) {
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                window.setDimAmount(0f)
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = true
                    isAppearanceLightNavigationBars = true
                }
            }
        }
        val enter = remember { Animatable(0f) }
        LaunchedEffect(Unit) { enter.animateTo(1f, tween(190)) }
        Surface(Modifier.fillMaxSize().graphicsLayer { alpha = enter.value }) {
            Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 480.dp).fillMaxSize()
                    .padding(horizontal = SaathSize.gutter, vertical = SaathSize.small),
                    horizontalAlignment = Alignment.CenterHorizontally, content = content)
            }
        }
    }
}

@Composable
internal fun VoiceInteractionPanel(
    panel: VoicePanel, inputLevel: () -> Float = { 0f }, event: (HomeEvent) -> Unit
) {
    val stop = { event(HomeEvent.Stop) }
    ReviewScreen(stop) {
        if (panel !is VoicePanel.Question) {
            Finish(panel, event)
            return@ReviewScreen
        }
        // Keep the guard across revisions, but never retain a previous question's
        // controls, scroll position or pending gestures.
        var lastChoice by remember { mutableStateOf<Long?>(null) }
        val interval = LocalViewConfiguration.current.doubleTapTimeoutMillis
        LaunchedEffect(lastChoice) {
            if (lastChoice != null) {
                delay(interval)
                lastChoice = null
            }
        }
        // Opening the action menu also stops speech. Keep the menu open when
        // that handoff creates a fresh manual review of the same request.
        var editing by remember(panel.options.person, panel.options.action, panel.options.number) { mutableStateOf(false) }
        key(panel.options.revision) {
            val ready = panel.cue != VoicePanel.Cue.TRANSCRIBING
            val answer: (Reply) -> Unit = { reply ->
                if ((ready || reply == Reply.UseTouch) && (reply != Reply.Confirm || lastChoice == null)) {
                    if (reply is Reply.Choose || reply is Reply.Select) lastChoice = panel.options.revision
                    event(HomeEvent.Answer(panel.options.revision, reply))
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { event(HomeEvent.Language) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.btn_language), color = SaathInk.subtle)
                }
                Spacer(Modifier.weight(1f))
                if (!panel.options.manual) {
                    if (panel.tapReason == null) {
                        TextButton(onClick = { answer(Reply.UseTouch) },
                            modifier = Modifier.weight(1f, fill = false).heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.use_touch), textAlign = TextAlign.Center)
                        }
                    }
                    IconButton(onClick = { answer(Reply.Repeat) }, enabled = ready) {
                        Icon(Icons.Default.Refresh, stringResource(R.string.repeat_question))
                    }
                }
            }
            when (panel) {
                is VoicePanel.Confirm -> {
                    var guarded by remember { mutableStateOf(panel.options.manual) }
                    LaunchedEffect(Unit) {
                        if (guarded) {
                            delay(interval)
                            guarded = false
                        }
                    }
                    val scroll = rememberScrollState()
                    Confirmation(panel, answer, ready && !guarded && lastChoice == null, scroll, inputLevel, editing) {
                        if (!editing && !panel.options.manual) answer(Reply.UseTouch)
                        editing = !editing
                    }
                    ReviewFooter(scroll, stop)
                }
                is VoicePanel.Clarify -> {
                    Clarification(panel, answer, Modifier.weight(1f).fillMaxWidth(), inputLevel) {
                        event(HomeEvent.Add)
                    }
                    ExitButton(if (panel.options.manual) R.string.btn_cancel else R.string.voice_stop_label, stop)
                }
            }
        }
    }
}

@Composable
internal fun ExitButton(label: Int, stop: () -> Unit) {
    TextButton(onClick = stop, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).pressFeedback()) {
        Text(stringResource(label), style = MaterialTheme.typography.titleMedium, color = SaathInk.subtle)
    }
}

@Composable
private fun ColumnScope.Finish(panel: VoicePanel, event: (HomeEvent) -> Unit) {
    val message = when (panel) {
        VoicePanel.PermissionDenied -> stringResource(R.string.permission_recovery)
        VoicePanel.ContactChanged -> stringResource(R.string.nav_changed)
        is VoicePanel.Success -> panel.result
        is VoicePanel.Error -> panel.reason
        else -> stringResource(R.string.speech_failed)
    }
    val recovery = when (panel) {
        is VoicePanel.Error -> panel.recovery
        VoicePanel.PermissionDenied -> Recovery.PERMISSIONS
        VoicePanel.ContactChanged -> Recovery.CONTACTS
        else -> Recovery.RETRY
    }
    val (label, action) = when (recovery) {
        Recovery.ADD_CONTACT -> R.string.btn_add_person to HomeEvent.Create
        Recovery.PERMISSIONS -> R.string.btn_settings to HomeEvent.Permissions
        Recovery.SETTINGS -> R.string.btn_settings to HomeEvent.Settings
        Recovery.CONTACTS, Recovery.CHOOSE_CONTACT -> R.string.btn_find_contact to HomeEvent.Find
        Recovery.RETRY -> R.string.ui_retry to HomeEvent.Retry
    }
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically)) {
        when {
            panel is VoicePanel.Success -> Icon(Icons.Default.CheckCircle, null, Modifier.size(52.dp), tint = SaathInk.deepGreen)
            recovery == Recovery.PERMISSIONS -> {
                HomeGlyph(HomeAction.Speak, Modifier.size(48.dp))
                Text(stringResource(R.string.permission_title), style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center)
            }
        }
        Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite; heading() },
            style = if (recovery == Recovery.PERMISSIONS) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center)
    }
    if (panel !is VoicePanel.Success) {
        PrimaryAction(stringResource(label), { event(action) })
        if (action != HomeEvent.Find) {
            TextButton(onClick = { event(HomeEvent.Find) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.btn_find_contact))
            }
        }
    }
    ExitButton(R.string.ui_close) { event(HomeEvent.Stop) }
}

@Composable
private fun QuestionCue(panel: VoicePanel.Question, inputLevel: () -> Float) {
    val status = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    when {
        panel.tapReason != null -> {
            Text(panel.tapReason.orEmpty(), status, textAlign = TextAlign.Center)
            Text(stringResource(R.string.voice_touch_only), status, textAlign = TextAlign.Center,
                color = SaathInk.subtle, style = MaterialTheme.typography.bodyMedium)
        }
        panel.cue == VoicePanel.Cue.LISTENING -> {
            VoiceWave(Modifier.size(112.dp, 40.dp), inputLevel = inputLevel)
            Text(stringResource(if (panel is VoicePanel.Confirm) R.string.revise_request else R.string.voice_state_listening),
                status, textAlign = TextAlign.Center, color = SaathInk.deepGreen, style = MaterialTheme.typography.bodyMedium)
        }
        panel.cue == VoicePanel.Cue.TRANSCRIBING -> Text(stringResource(R.string.transcribing), status, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun Identity(name: String, number: String?, portrait: String?) {
    val appear = remember(name, number) { Animatable(0f) }
    LaunchedEffect(appear) { appear.animateTo(1f, tween(270)) }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PersonAvatar(name, Modifier.padding(bottom = 12.dp).size(88.dp).graphicsLayer {
            alpha = appear.value
            scaleX = .76f + .24f * appear.value
            scaleY = scaleX
        }, portrait)
        Text(name, Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        number?.let { Text(it, color = SaathInk.subtle, textAlign = TextAlign.Center) }
    }
}

internal fun CommandType.label() = when (this) {
    CommandType.VOICE_CALL -> R.string.choose_voice
    CommandType.VIDEO_CALL -> R.string.choose_video
    CommandType.OPEN_CHAT -> R.string.choose_chat
    CommandType.FIND -> R.string.choose_find
    CommandType.CHOOSE_PHOTO -> R.string.photo_choose
    else -> null
}

@Composable
private fun ColumnScope.Confirmation(
    panel: VoicePanel.Confirm, answer: (Reply) -> Unit, canApprove: Boolean,
    scroll: ScrollState, inputLevel: () -> Float, editing: Boolean, toggle: () -> Unit
) {
    val options = panel.options
    val action = options.action?.label()
    val call = options.action == CommandType.VIDEO_CALL || options.action == CommandType.VOICE_CALL
    val ready = panel.cue != VoicePanel.Cue.TRANSCRIBING
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(1f))
        Column(Modifier.fillMaxWidth().padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Identity(options.person ?: panel.prompt, options.number, options.portrait)
            if (editing) ChangePerson(ready, answer)
            if (action != null) {
                val change = stringResource(R.string.change_action)
                val label = stringResource(action)
                val angle = animateFloatAsState(if (editing) 180f else 0f, tween(180), label = "Action menu")
                TextButton(onClick = toggle, enabled = ready,
                    modifier = Modifier.heightIn(min = 48.dp).semantics {
                        contentDescription = change
                        stateDescription = label
                    }) {
                    ActionIcon(options.action)
                    Spacer(Modifier.width(8.dp))
                    Text(label, style = MaterialTheme.typography.titleLarge)
                    Icon(Icons.Default.KeyboardArrowDown, null, Modifier.padding(start = 4.dp).graphicsLayer { rotationZ = angle.value })
                }
            }
            QuestionCue(panel, inputLevel)
            if (editing) ActionChoices(panel, answer)
        }
        Spacer(Modifier.weight(1f))
        if (!editing) {
            if (action != null && options.person != null) {
                Text(stringResource(when {
                    call && options.number != null -> R.string.confirm_link_call
                    call -> R.string.confirm_manual_call
                    options.number != null -> R.string.confirm_link_chat
                    else -> R.string.confirm_manual_chat
                }), Modifier.padding(horizontal = 8.dp, vertical = 20.dp), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium, color = SaathInk.subtle)
            }
            PrimaryAction(stringResource(R.string.open_whatsapp), { answer(Reply.Confirm) }, enabled = canApprove)
        }
    }
}

@Composable
private fun ChangePerson(ready: Boolean, answer: (Reply) -> Unit) {
    TextButton(onClick = { answer(Reply.ChangePerson) }, enabled = ready, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(stringResource(R.string.change_person))
    }
}

@Composable
private fun ActionChoices(panel: VoicePanel.Question, answer: (Reply) -> Unit) {
    panel.options.actions.forEach { type ->
        ActionRow(type, enabled = panel.cue != VoicePanel.Cue.TRANSCRIBING) { answer(Reply.Choose(type)) }
    }
}

@Composable
private fun Clarification(
    panel: VoicePanel.Clarify, answer: (Reply) -> Unit, modifier: Modifier, inputLevel: () -> Float,
    add: () -> Unit
) {
    val options = panel.options
    val ready = panel.cue != VoicePanel.Cue.TRANSCRIBING
    val empty = options.person == null && options.people.isEmpty() && options.actions.isEmpty()
    val question = when {
        empty -> stringResource(R.string.msg_no_contacts)
        options.multipleMatches || (options.manual && options.person == null) -> stringResource(R.string.pick_person)
        options.person == null -> panel.prompt
        options.action == CommandType.CALL -> stringResource(R.string.pick_call)
        else -> stringResource(R.string.pick_action)
    }
    LazyColumn(modifier, horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
        item {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.person?.let { Identity(it, options.number, options.portrait) }
                Text(question, Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                QuestionCue(panel, inputLevel)
                ActionChoices(panel, answer)
                if (empty) PrimaryAction(stringResource(R.string.btn_add_person), add)
                else if (options.people.isEmpty() || options.multipleMatches) ChangePerson(ready, answer)
            }
        }
        itemsIndexed(options.people) { index, person ->
            Surface(onClick = { answer(Reply.Select(person.id)) }, enabled = ready,
                modifier = Modifier.fillMaxWidth().pressFeedback().semantics { role = Role.Button }) {
                Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    PersonAvatar(person.label, portrait = person.portrait)
                    Column(Modifier.weight(1f)) {
                        Text(if (options.manual) person.label else "${index + 1}. ${person.label}",
                            style = MaterialTheme.typography.titleMedium)
                        person.number?.let { Text(it, color = SaathInk.subtle) }
                    }
                }
            }
        }
    }
}
