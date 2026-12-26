package `in`.saath.voice.ui

import android.Manifest
import `in`.saath.voice.domain.interaction.canInteract
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.saath.voice.R
import `in`.saath.voice.backend.BackendState
import `in`.saath.voice.language.Language
import `in`.saath.voice.domain.interaction.Recovery
import `in`.saath.voice.domain.command.CommandType
import `in`.saath.voice.permission.PermissionManager
import org.koin.androidx.viewmodel.ext.android.viewModel

class MainActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_START_VOICE = "in.saath.voice.EXTRA_START_VOICE"
    }

    private val model: HomeViewModel by viewModel()
    private var pendingResult: Boolean? = null
    private var resumed = false
    private var interrupted = false
    private val microphone = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Runtime permission results can arrive before the activity is resumed.
        if (resumed) model.permissionResult(it, !canInteract()) else pendingResult = it
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render {
            val state by model.state.collectAsStateWithLifecycle()
            HomeScreen(state = state, event = ::handle)
        }
        if (savedInstanceState != null || !canInteract()) intent.removeExtra(EXTRA_START_VOICE)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // A warm shortcut can pause and immediately resume this same activity.
        if (interrupted || !canInteract() || model.state.value.voice?.finished == false) intent.removeExtra(EXTRA_START_VOICE)
        setIntent(intent)
    }

    override fun onPostResume() {
        super.onPostResume()
        resumed = true
        interrupted = false
        val locked = !canInteract()
        pendingResult?.let { model.permissionResult(it, locked) }
        pendingResult = null
        model.returned()
        if (consumeVoiceShortcut(intent, locked)) handle(HomeEvent.Speak)
    }

    override fun onResume() {
        super.onResume()
        model.refreshLanguage()
    }

    override fun onPause() {
        resumed = false
        interrupted = model.state.value.voice?.finished == false
        if (interrupted) model.foregroundLost()
        super.onPause()
    }

    override fun onStop() {
        pendingResult = null
        interrupted = false
        model.foregroundLost()
        super.onStop()
    }

    private fun handle(event: HomeEvent) {
        if (event != HomeEvent.Stop && (!resumed || !canInteract())) return model.dismiss()
        when (event) {
            HomeEvent.Language -> startActivity(Intent(this, LanguageSelectActivity::class.java))
            HomeEvent.Settings -> startActivity(Intent(this, SettingsActivity::class.java))
            HomeEvent.Add -> startActivity(Intent(this, ContactSetupActivity::class.java))
            HomeEvent.Find -> startActivity(Intent(this, ContactListActivity::class.java))
            HomeEvent.Speak -> if (PermissionManager.hasRecordAudio(this)) model.start(true)
                else if (model.requestPermission()) microphone.launch(Manifest.permission.RECORD_AUDIO)
            is HomeEvent.Answer -> model.answer(event.revision, event.reply)
            is HomeEvent.Retry -> {
                if (model.state.value.voice?.finished != true) return
                model.dismiss()
                handle(HomeEvent.Speak)
            }
            is HomeEvent.Create -> {
                model.dismiss()
                handle(HomeEvent.Add)
            }
            HomeEvent.Stop -> model.dismiss()
            HomeEvent.Permissions -> {
                model.dismiss()
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
            }
        }
    }
}

internal fun consumeVoiceShortcut(intent: Intent, locked: Boolean): Boolean {
    val requested = intent.getBooleanExtra(MainActivity.EXTRA_START_VOICE, false)
    intent.removeExtra(MainActivity.EXTRA_START_VOICE)
    return requested && !locked && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0
}

internal sealed interface HomeEvent {
    data object Language : HomeEvent
    data object Settings : HomeEvent
    data object Add : HomeEvent
    data object Find : HomeEvent
    data object Speak : HomeEvent
    data class Answer(val revision: Long, val reply: Reply) : HomeEvent
    data object Stop : HomeEvent
    data object Permissions : HomeEvent
    data object Retry : HomeEvent
    data object Create : HomeEvent
}

@Composable
private fun HomeScreen(modifier: Modifier = Modifier, state: HomeState, event: (HomeEvent) -> Unit) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.app_name), Modifier.weight(1f), color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            val languageLabel = stringResource(R.string.btn_language)
            FilledTonalButton(
                onClick = { event(HomeEvent.Language) },
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = languageLabel },
                contentPadding = PaddingValues(horizontal = 14.dp)
            ) {
                Text(stringResource(state.language.label), style = MaterialTheme.typography.titleMedium)
                Icon(Icons.Default.ArrowDropDown, null)
            }
            IconButton(onClick = { event(HomeEvent.Settings) }) {
                Icon(Icons.Default.Settings, stringResource(R.string.btn_settings))
            }
        }
        Column(
            Modifier.fillMaxWidth().padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(stringResource(R.string.home_question), Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center,
                fontWeight = FontWeight.SemiBold)
            Microphone(onSpeak = { event(HomeEvent.Speak) })
            Text(stringResource(R.string.home_speak), color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            val hint = stringResource(if (state.hasContacts) R.string.home_example else R.string.home_empty)
            Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        }
        Column(
            Modifier.fillMaxWidth().padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FilledTonalButton(
                onClick = { event(HomeEvent.Find) }, modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            ) {
                Icon(Icons.Default.Search, null)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.btn_find_contact), style = MaterialTheme.typography.titleMedium)
            }
            OutlinedButton(
                onClick = { event(HomeEvent.Add) }, modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
                shape = MaterialTheme.shapes.medium
            ) {
                Icon(Icons.Default.Add, null)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.btn_add_person), style = MaterialTheme.typography.titleMedium)
            }
            TextButton(onClick = { event(HomeEvent.Settings) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(stringResource(state.backend.providerName))
            }
        }
    }
    state.voice?.let { panel ->
        // A revised question starts at the top, even if the old list was scrolled down.
        key((panel as? VoicePanel.Question)?.options?.revision) {
            VoiceInteractionPanel(panel = panel, event = event)
        }
    }
}

@Composable
private fun Microphone(modifier: Modifier = Modifier, onSpeak: () -> Unit) {
    val label = stringResource(R.string.home_speak)
    val colors = MaterialTheme.colorScheme
    Box(modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val radius = size.height / 2
            drawCircle(colors.primaryContainer, radius)
            val levels = listOf(.14f, .24f, .12f, .34f, .46f, .22f, .10f)
            val gap = (center.x - radius) / (levels.size + 1)
            if (gap > 3.dp.toPx()) {
                levels.forEachIndexed { index, level ->
                    for (side in listOf(-1, 1)) {
                        val x = center.x + side * (radius + gap * (index + 1))
                        val height = radius * level
                        drawLine(colors.primary.copy(alpha = .55f), Offset(x, center.y - height),
                            Offset(x, center.y + height), gap * .42f, StrokeCap.Round)
                    }
                }
            }
        }
        Surface(
            onClick = onSpeak,
            modifier = Modifier.padding(16.dp).size(136.dp).semantics {
                contentDescription = label
                role = Role.Button
            },
            color = colors.primary, shape = CircleShape
        ) {
            Canvas(Modifier.padding(32.dp)) {
                val w = size.width / 24
                drawRoundRect(colors.onPrimary, Offset(9 * w, 2 * w), Size(6 * w, 12 * w), CornerRadius(3 * w))
                drawArc(colors.onPrimary, 0f, 180f, false, Offset(5 * w, 4 * w), Size(14 * w, 14 * w),
                    style = Stroke(2 * w, cap = StrokeCap.Round))
                drawLine(colors.onPrimary, Offset(12 * w, 18 * w), Offset(12 * w, 22 * w), 2 * w, StrokeCap.Round)
            }
        }
    }
}

@Composable
internal fun VoiceInteractionPanel(modifier: Modifier = Modifier, panel: VoicePanel, event: (HomeEvent) -> Unit) {
    val done = panel.finished
    val message = when (panel) {
        VoicePanel.Loading -> stringResource(R.string.ui_loading)
        VoicePanel.Listening -> stringResource(R.string.voice_state_listening)
        VoicePanel.Transcribing -> stringResource(R.string.transcribing)
        VoicePanel.Acting -> stringResource(R.string.voice_state_performing_action)
        VoicePanel.PermissionDenied -> stringResource(R.string.widget_permission_missing)
        VoicePanel.Unavailable -> stringResource(R.string.speech_failed)
        is VoicePanel.Understanding -> stringResource(R.string.voice_state_understanding) + " " + panel.transcript
        is VoicePanel.Clarify -> panel.prompt
        is VoicePanel.Confirm -> panel.prompt
        is VoicePanel.Success -> panel.result
        is VoicePanel.Error -> panel.reason
    }
    val question = panel as? VoicePanel.Question
    val cue = question?.cue
    fun answer(reply: Reply) {
        if (question != null) event(HomeEvent.Answer(question.options.revision, reply))
    }
    AlertDialog(
        modifier = modifier, onDismissRequest = { event(HomeEvent.Stop) },
        title = { Text(stringResource(R.string.voice_panel_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (!done && question == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.titleLarge)
                val status = when {
                    question?.tapReason != null -> question.tapReason
                    cue == VoicePanel.Cue.LISTENING -> stringResource(R.string.voice_state_listening)
                    cue == VoicePanel.Cue.TRANSCRIBING -> stringResource(R.string.transcribing)
                    done -> stringResource(R.string.voice_ended)
                    else -> null
                }
                if (status != null) Text(status, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                if (question != null) {
                    val options = question.options
                    options.number?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
                    if (question.tapReason != null) {
                        Text(stringResource(R.string.voice_touch_only), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    } else if (panel is VoicePanel.Confirm && cue == VoicePanel.Cue.LISTENING) {
                        Text(stringResource(R.string.revise_request))
                    }
                    options.actions.forEach { type ->
                        val label = when (type) {
                            CommandType.VOICE_CALL -> R.string.choose_voice
                            CommandType.VIDEO_CALL -> R.string.choose_video
                            CommandType.OPEN_CHAT -> R.string.choose_chat
                            CommandType.FIND -> R.string.choose_find
                            else -> return@forEach
                        }
                        OutlinedButton(onClick = { answer(Reply.Choose(type)) }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(label))
                        }
                    }
                    if (options.people.isNotEmpty()) {
                        LazyColumn(Modifier.heightIn(max = 240.dp)) {
                            itemsIndexed(options.people) { index, person ->
                                OutlinedButton(onClick = { answer(Reply.Select(person.id)) }, modifier = Modifier.fillMaxWidth()) {
                                    val detail = person.number?.let { "\n$it" }.orEmpty()
                                    Text("${index + 1}. ${person.label}$detail")
                                }
                            }
                        }
                    }
                    OutlinedButton(onClick = { answer(Reply.ChangePerson) }) {
                        Text(stringResource(R.string.change_person))
                    }
                    OutlinedButton(onClick = { answer(Reply.Repeat) }) { Text(stringResource(R.string.repeat_question)) }
                }
                if (panel is VoicePanel.Error && panel.recovery == Recovery.ADD_CONTACT) {
                    OutlinedButton(onClick = { event(HomeEvent.Create) }) {
                        Text(stringResource(R.string.btn_add_person))
                    }
                }
            }
        },
        confirmButton = {
            when (panel) {
                is VoicePanel.Confirm -> Button(enabled = cue != VoicePanel.Cue.TRANSCRIBING,
                    onClick = { answer(Reply.Confirm) }) { Text(stringResource(R.string.open_whatsapp)) }
                is VoicePanel.Error, VoicePanel.Unavailable -> Button(onClick = { event(HomeEvent.Retry) }) {
                    Text(stringResource(R.string.ui_retry))
                }
                VoicePanel.PermissionDenied -> Button(onClick = { event(HomeEvent.Permissions) }) { Text(stringResource(R.string.btn_settings)) }
                else -> Unit
            }
        },
        dismissButton = {
            TextButton(onClick = { event(HomeEvent.Stop) }) {
                Text(stringResource(when {
                    done -> R.string.ui_close
                    panel is VoicePanel.Confirm -> R.string.btn_cancel
                    else -> R.string.voice_stop_label
                }))
            }
        }
    )
}

@Preview(showSystemUi = true)
@Preview(showSystemUi = true, locale = "bn", fontScale = 1.3f)
@Composable
private fun HomeAndMicrophonePreview() {
    SaathTheme { HomeScreen(state = HomeState(Language.HINDI, BackendState()), event = {}) }
}

@Preview
@Composable
private fun VoicePanelPreview() {
    SaathTheme { VoiceInteractionPanel(panel = VoicePanel.Confirm(stringResource(R.string.str_confirmation_find, "Maya")), event = {}) }
}
