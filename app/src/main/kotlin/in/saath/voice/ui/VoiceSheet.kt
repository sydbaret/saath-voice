package `in`.saath.voice.ui

import `in`.saath.voice.R
import `in`.saath.voice.domain.command.CommandType
import `in`.saath.voice.domain.interaction.Recovery
import android.animation.ValueAnimator
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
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

@Composable
private fun VoicePanelContent(
    panel: VoicePanel, event: (HomeEvent) -> Unit,
    modifier: Modifier = Modifier,
    blocking: Boolean = true
) {
    val stop = { event(HomeEvent.Stop) }
    BoxWithConstraints(modifier.fillMaxWidth().then(if (blocking) Modifier.fillMaxHeight() else Modifier.heightIn(max = SaathSize.shallowHeight)),
        contentAlignment = Alignment.BottomCenter) {
        val shallow = maxHeight < SaathSize.landscapeHeight
        val full = maxHeight <= SaathSize.shortHeight || LocalDensity.current.fontScale > 1.3f
        val inset = if (full) SaathSize.medium else SaathSize.gutter
        if (!full) {
            Box(Modifier.align(Alignment.TopCenter).statusBarsPadding()
                .height(SaathSize.voiceHeader).clearAndSetSemantics {}, contentAlignment = Alignment.Center) { Brand() }
        }
        Surface(
            Modifier.widthIn(max = SaathSize.maxWidth)
                .then(if (full) Modifier else Modifier.statusBarsPadding().padding(top = SaathSize.voiceHeader)),
            shape = if (full) RectangleShape else RoundedCornerShape(
                topStart = SaathSize.section, topEnd = SaathSize.section
            ),
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                Modifier.safeDrawingPadding().padding(horizontal = inset).padding(top = inset, bottom = SaathSize.small),
                verticalArrangement = Arrangement.spacedBy(SaathSize.small, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                TextButton(
                    onClick = { event(HomeEvent.Language) },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(stringResource(R.string.btn_language))
                }
                // A quick second tap on a choice must not land on the next
                // question's Open button. No reply is queued or sent later.
                var lastChoice by remember { mutableStateOf<Long?>(null) }
                val interval = LocalViewConfiguration.current.doubleTapTimeoutMillis
                LaunchedEffect(lastChoice) {
                    if (lastChoice != null) {
                        delay(interval)
                        lastChoice = null
                    }
                }
                val question = panel as? VoicePanel.Question
                // Keep the window, replace the controls. A finger down on an earlier
                // question must not be lifted on a new recipient's approval button.
                key(question?.options?.revision) {
                    val scroll = rememberScrollState()
                    val body = Modifier.weight(1f).fillMaxWidth()
                    val answer: (Reply) -> Unit = { reply ->
                        if (question != null && question.cue != VoicePanel.Cue.TRANSCRIBING) {
                            if (reply is Reply.Choose || reply is Reply.Select) lastChoice = question.options.revision
                            if (reply != Reply.Confirm || lastChoice == null) {
                                event(HomeEvent.Answer(question.options.revision, reply))
                            }
                        }
                    }
                    if (panel is VoicePanel.Clarify) {
                        Clarification(panel, answer, body, shallow)
                    } else {
                        Column(
                            body.verticalScroll(scroll),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(SaathSize.medium, Alignment.CenterVertically)
                        ) {
                            if (panel is VoicePanel.Confirm) Confirmation(panel, answer, shallow, lastChoice == null, stop)
                            else VoiceStatus(panel, shallow)
                        }
                    }
                    when {
                        panel is VoicePanel.Confirm -> ReviewFooter(scroll, stop)
                        panel is VoicePanel.Clarify -> ExitButton(R.string.voice_stop_label, stop)
                        panel.finished -> FinishActions(panel, event, shallow)
                        else -> PrimaryAction(stringResource(R.string.voice_stop_label), stop)
                    }
                }
            }
        }
    }
}

@Composable
internal fun VoiceInteractionPanel(modifier: Modifier = Modifier, panel: VoicePanel, event: (HomeEvent) -> Unit) {
    val stop = { event(HomeEvent.Stop) }
    val isBlocking = when (panel) {
        is VoicePanel.Loading, is VoicePanel.Listening, is VoicePanel.Transcribing,
        is VoicePanel.Understanding, is VoicePanel.Acting, is VoicePanel.Clarify,
        is VoicePanel.Confirm -> true
        else -> false
    }
    if (isBlocking) {
        Dialog(onDismissRequest = stop, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            val view = LocalView.current
            val light = MaterialTheme.colorScheme.surface.luminance() > .5f
            SideEffect {
                (view.parent as? DialogWindowProvider)?.window?.let { window ->
                    WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = light
                        isAppearanceLightNavigationBars = light
                    }
                }
            }
            VoicePanelContent(panel, event, modifier, blocking = true)
        }
    } else {
        VoicePanelContent(panel, event, modifier, blocking = false)
    }
}

@Composable
private fun ExitButton(label: Int, stop: () -> Unit) {
    TextButton(
        onClick = stop, modifier = Modifier.fillMaxWidth().heightIn(min = SaathSize.touch).pressFeedback(),
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
    ) { Text(stringResource(label), style = MaterialTheme.typography.titleMedium) }
}

@Composable
private fun FinishActions(panel: VoicePanel, event: (HomeEvent) -> Unit, shallow: Boolean) {
    if (panel is VoicePanel.Success) {
        PrimaryAction(stringResource(R.string.ui_close), { event(HomeEvent.Stop) })
        return
    }
    val recovery = when (panel) {
        is VoicePanel.Error -> panel.recovery
        VoicePanel.PermissionDenied -> Recovery.PERMISSIONS
        else -> Recovery.RETRY
    }
    val (label, action) = when (recovery) {
        Recovery.ADD_CONTACT -> R.string.btn_add_person to HomeEvent.Create
        Recovery.PERMISSIONS -> R.string.btn_settings to HomeEvent.Permissions
        Recovery.SETTINGS -> R.string.btn_settings to HomeEvent.Settings
        else -> R.string.ui_retry to HomeEvent.Retry
    }
    if (shallow) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { ExitButton(R.string.ui_close) { event(HomeEvent.Stop) } }
            PrimaryAction(stringResource(label), { event(action) }, Modifier.weight(2f))
        }
    } else {
        PrimaryAction(stringResource(label), { event(action) })
        ExitButton(R.string.ui_close) { event(HomeEvent.Stop) }
    }
}

@Composable
private fun VoiceStatus(panel: VoicePanel, shallow: Boolean) {
    val message = when (panel) {
        VoicePanel.Loading -> stringResource(R.string.ui_loading)
        VoicePanel.Listening -> stringResource(R.string.voice_state_listening)
        VoicePanel.Transcribing, is VoicePanel.Understanding -> stringResource(R.string.transcribing)
        VoicePanel.Acting -> stringResource(R.string.voice_state_performing_action)
        VoicePanel.PermissionDenied -> stringResource(R.string.permission_recovery)
        VoicePanel.Unavailable -> stringResource(R.string.speech_failed)
        is VoicePanel.Success -> panel.result
        is VoicePanel.Error -> panel.reason
        is VoicePanel.Question -> return
    }
    val symbol = @Composable {
        when {
            panel == VoicePanel.Listening -> ListeningCue(Modifier.size(
                if (shallow) SaathSize.route else SaathSize.landscapeAction
            ))
            panel is VoicePanel.Success -> Icon(Icons.Default.CheckCircle, null, Modifier.size(SaathSize.action),
                tint = MaterialTheme.colorScheme.primary)
            panel.finished -> Icon(Icons.Default.Warning, null, Modifier.size(SaathSize.touch),
                tint = MaterialTheme.colorScheme.tertiary)
            else -> ProcessingCue()
        }
    }
    val description = @Composable {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(SaathSize.small, Alignment.CenterVertically)) {
            Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite; heading() },
                style = if (panel.finished) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center)
            if (panel == VoicePanel.Listening) {
                Text(stringResource(R.string.listening_hint), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center)
            }
        }
    }
    if (shallow) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SaathSize.gutter, Alignment.CenterHorizontally)) {
            symbol()
            description()
        }
    } else {
        symbol()
        description()
    }
}

@Composable
private fun ProcessingCue() {
    if (ValueAnimator.areAnimatorsEnabled()) {
        CircularProgressIndicator(Modifier.size(SaathSize.routeIcon).clearAndSetSemantics {}, strokeWidth = 3.dp)
    } else Icon(Icons.Default.MoreVert, null, Modifier.size(SaathSize.routeIcon).rotate(90f),
        tint = MaterialTheme.colorScheme.primary)
}

@Composable
private fun QuestionCue(panel: VoicePanel.Question) {
    val status = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    when {
        panel.tapReason != null -> {
            Text(panel.tapReason.orEmpty(), status, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            Text(stringResource(R.string.voice_touch_only), status, textAlign = TextAlign.Center)
        }
        panel.cue == VoicePanel.Cue.LISTENING -> Row(
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SaathSize.small, Alignment.CenterHorizontally)
        ) {
            ListeningCue(Modifier.size(SaathSize.touch))
            Text(stringResource(if (panel is VoicePanel.Confirm) R.string.revise_request else R.string.voice_state_listening),
                status, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        }
        panel.cue == VoicePanel.Cue.TRANSCRIBING -> Row(
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SaathSize.medium, Alignment.CenterHorizontally)
        ) {
            ProcessingCue()
            Text(stringResource(R.string.transcribing), status)
        }
    }
}

@Composable
private fun Identity(name: String, number: String?, shallow: Boolean) {
    if (!shallow) PersonAvatar(name, Modifier.size(SaathSize.action))
    Text(name, Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
    number?.let { Text(it, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center) }
}

private fun CommandType.label() = when (this) {
    CommandType.VOICE_CALL -> R.string.choose_voice
    CommandType.VIDEO_CALL -> R.string.choose_video
    CommandType.OPEN_CHAT -> R.string.choose_chat
    CommandType.FIND -> R.string.choose_find
    else -> null
}

@Composable
private fun Confirmation(
    panel: VoicePanel.Confirm, answer: (Reply) -> Unit, shallow: Boolean, canApprove: Boolean, onCancel: () -> Unit
) {
    val options = panel.options
    val action = options.action?.label()
    val call = options.action == CommandType.VIDEO_CALL || options.action == CommandType.VOICE_CALL
    val ready = panel.cue != VoicePanel.Cue.TRANSCRIBING
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(SaathSize.medium, Alignment.CenterVertically)) {
        Identity(if (action != null) options.person ?: panel.prompt else panel.prompt, options.number, shallow)
        if (action != null && options.person != null) {
            Text(stringResource(action), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            Text(stringResource(when {
                call && options.number != null -> R.string.confirm_link_call
                call -> R.string.confirm_manual_call
                options.number != null -> R.string.confirm_link_chat
                else -> R.string.confirm_manual_chat
            }), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (call) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(SaathSize.small),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = { onCancel() },
                modifier = Modifier.heightIn(min = SaathSize.touch),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
            ) { Text(stringResource(R.string.btn_cancel), style = MaterialTheme.typography.titleMedium) }
            Button(
                onClick = { answer(Reply.Confirm) },
                modifier = Modifier.heightIn(min = SaathSize.touch)
            ) { Text(stringResource(R.string.open_whatsapp), style = MaterialTheme.typography.titleMedium) }
        }
    } else {
        PrimaryAction(stringResource(R.string.open_whatsapp), { answer(Reply.Confirm) }, enabled = ready && canApprove)
    }
}

@Composable
private fun QuestionTools(panel: VoicePanel.Question, answer: (Reply) -> Unit) {
    val ready = panel.cue != VoicePanel.Cue.TRANSCRIBING
    FlowRow(
        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(SaathSize.small, Alignment.CenterHorizontally)
    ) {
        if (panel is VoicePanel.Confirm || panel.options.people.isEmpty() || panel.options.multipleMatches) {
            FilledTonalButton(onClick = { answer(Reply.ChangePerson) }, enabled = ready,
                modifier = Modifier.heightIn(min = SaathSize.touch).pressFeedback()) { Text(stringResource(R.string.change_person)) }
        }
        TextButton(onClick = { answer(Reply.Repeat) }, enabled = ready,
            modifier = Modifier.heightIn(min = SaathSize.touch)) { Text(stringResource(R.string.repeat_question)) }
    }
}

@Composable
private fun ActionChoices(panel: VoicePanel.Question, answer: (Reply) -> Unit) {
    panel.options.actions.forEach { type ->
        val label = type.label() ?: return@forEach
        FilledTonalButton(
            onClick = { answer(Reply.Choose(type)) }, enabled = panel.cue != VoicePanel.Cue.TRANSCRIBING,
            modifier = Modifier.fillMaxWidth().heightIn(min = SaathSize.action).pressFeedback(),
            shape = MaterialTheme.shapes.medium
        ) { Text(stringResource(label), style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
private fun Clarification(panel: VoicePanel.Clarify, answer: (Reply) -> Unit, modifier: Modifier, shallow: Boolean) {
    val options = panel.options
    val question = when {
        options.multipleMatches -> stringResource(R.string.pick_person)
        options.person == null -> panel.prompt
        options.action == CommandType.CALL -> stringResource(R.string.pick_call)
        else -> stringResource(R.string.pick_action)
    }
    LazyColumn(
        modifier, horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SaathSize.small, Alignment.CenterVertically)
    ) {
        item {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(SaathSize.small, Alignment.CenterVertically)) {
                options.person?.let { Identity(it, options.number, shallow) }
                Text(question, Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                QuestionCue(panel)
                ActionChoices(panel, answer)
                if (options.people.isEmpty() || options.people.size > 4) QuestionTools(panel, answer)
            }
        }
        itemsIndexed(options.people) { index, person ->
            Surface(
                onClick = { answer(Reply.Select(person.id)) }, enabled = panel.cue != VoicePanel.Cue.TRANSCRIBING,
                modifier = Modifier.fillMaxWidth().pressFeedback().semantics { role = Role.Button },
                color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium
            ) {
                Row(
                    Modifier.padding(SaathSize.medium), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SaathSize.medium, Alignment.CenterHorizontally)
                ) {
                    PersonAvatar(person.label)
                    Column(Modifier.weight(1f)) {
                        Text("${index + 1}. ${person.label}", style = MaterialTheme.typography.titleMedium)
                        person.number?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
        if (options.people.size in 1..4) item { QuestionTools(panel, answer) }
    }
}
