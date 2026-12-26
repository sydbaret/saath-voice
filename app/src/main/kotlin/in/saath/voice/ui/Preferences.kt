package `in`.saath.voice.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.saath.voice.R
import `in`.saath.voice.backend.BackendConnectionManager
import `in`.saath.voice.backend.BackendState
import `in`.saath.voice.backend.BridgeIssue
import `in`.saath.voice.language.Language
import `in`.saath.voice.language.LanguageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

internal val Language.label: Int
    get() = when (this) {
        Language.BENGALI -> R.string.language_bn
        Language.HINDI -> R.string.language_hi
        Language.ENGLISH -> R.string.language_en
        Language.KANADA -> R.string.language_kn
        Language.TAMIL -> R.string.language_ta
        Language.TELGU -> R.string.language_te
        Language.ODIA -> R.string.language_or
        Language.MALYALAM -> R.string.language_ml
        Language.PUNJABI -> R.string.language_pa
        Language.ASSAMESE -> R.string.language_as
    }

internal class LanguageViewModel(private val languages: LanguageManager) : ViewModel() {
    private val selected = MutableStateFlow(languages.current)
    val state = selected.asStateFlow()

    fun choose(language: Language) {
        languages.setLanguage(language)
        selected.value = language
    }
}

class LanguageSelectActivity : AppCompatActivity() {
    private val model: LanguageViewModel by viewModel()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render {
            val language by model.state.collectAsStateWithLifecycle()
            LanguageScreen(selected = language, back = ::finish, choose = {
                model.choose(it)
                finish()
            })
        }
    }
}

@Composable
internal fun LanguageScreen(
    modifier: Modifier = Modifier,
    selected: Language,
    back: () -> Unit,
    choose: (Language) -> Unit
) {
    Page(modifier, R.string.choose_language, back) {
        Column(Modifier.selectableGroup()) {
            Language.values().forEach { language ->
                val active = selected == language
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 60.dp).pressFeedback()
                        .selectable(active, role = Role.RadioButton, onClick = { choose(language) })
                        .padding(vertical = SaathSize.medium),
                    horizontalArrangement = Arrangement.spacedBy(SaathSize.medium),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Pass the language of each name to Android's text rendering and accessibility services.
                    val name = stringResource(language.label)
                    Text(buildAnnotatedString {
                        withStyle(SpanStyle(localeList = LocaleList(language.code))) { append(name) }
                    }, Modifier.weight(1f),
                        style = if (active) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge)
                    if (active) Icon(Icons.Default.Check, null, tint = SaathInk.deepGreen)
                }
            }
        }
    }
}

internal val BackendState.providerName: Int
    get() = when {
        connecting -> R.string.connecting
        !speechReady -> R.string.speech_paused
        connected -> R.string.voice_provider_sarvam
        else -> R.string.voice_provider_android
    }

internal class SettingsViewModel(private val backend: BackendConnectionManager) : ViewModel() {
    val state = backend.state
    fun connect(certificate: ByteArray, code: String) = backend.connect(certificate, code)
    fun disconnect() = backend.disconnect()
    fun unpair() { backend.unpair() }
}

class SettingsActivity : AppCompatActivity() {
    private val model: SettingsViewModel by viewModel()
    private val languages: LanguageManager by inject()
    private val directory = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            setResult(RESULT_OK, result.data)
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        render {
            val state = model.state.collectAsStateWithLifecycle().value
            // The connection can expire or change between drawing a control and handling its tap.
            fun currentSession() = model.state.value == state
            SettingsScreen(
                state = state, back = ::finish,
                connect = { certificate, code -> if (currentSession()) model.connect(certificate, code) },
                disconnect = { if (currentSession()) model.disconnect() },
                unpair = { if (currentSession()) model.unpair() },
                accessibility = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                language = languages.current,
                chooseLanguage = { startActivity(Intent(this, LanguageSelectActivity::class.java)) },
                contacts = {
                    directory.launch(Intent(this, ContactListActivity::class.java)
                        .putExtra(ContactListActivity.PICK_CONTACT, true))
                }
            )
        }
    }
}

@Composable
internal fun SettingsScreen(
    modifier: Modifier = Modifier,
    state: BackendState,
    back: () -> Unit,
    connect: (ByteArray, String) -> Unit,
    disconnect: () -> Unit,
    unpair: () -> Unit,
    accessibility: () -> Unit,
    language: Language,
    chooseLanguage: () -> Unit,
    contacts: () -> Unit
) {
    var showConsent by remember { mutableStateOf(false) }
    var privacy by rememberSaveable { mutableStateOf(false) }
    Page(modifier, R.string.btn_settings, back) {
        SettingsLink(R.string.btn_language, chooseLanguage, value = language.label)
        HorizontalDivider()
        SettingsGroup(R.string.voice_provider_label) {
            // Discard open confirmations, pending file reads and codes when the session changes.
            key(state.generation) {
                SpeechPreferences(state, connect, disconnect, unpair)
            }
        }
        HorizontalDivider()
        SettingsGroup(R.string.settings_accessibility) {
            SettingsLink(
                label = R.string.accessibility_open,
                onClick = { showConsent = true },
                detail = R.string.accessibility_optional
            )
        }
        HorizontalDivider()
        SettingsGroup(R.string.settings_privacy) {
            SettingsLink(label = R.string.btn_find_contact, onClick = contacts)
            Disclosure(stringResource(R.string.privacy_details), privacy, { privacy = !privacy }) {
                Explanation(R.string.contact_storage_notice, reveal = true)
            }
        }
    }
    if (showConsent) {
        DecisionDialog(
            title = R.string.accessibility_heading,
            action = R.string.accessibility_continue, dismiss = { showConsent = false },
            confirm = {
                if (showConsent) {
                    showConsent = false
                    accessibility()
                }
            }
        ) {
            Text(stringResource(R.string.accessibility_disclosure), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun SettingsGroup(title: Int, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            stringResource(title), Modifier.padding(top = SaathSize.tiny).semantics { heading() },
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        content()
    }
}

@Composable
private fun SettingsLink(label: Int, onClick: () -> Unit, value: Int? = null, detail: Int? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = SaathSize.action).pressFeedback()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = SaathSize.medium),
        horizontalArrangement = Arrangement.spacedBy(SaathSize.small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SaathSize.tiny)) {
            Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
            if (detail != null) Explanation(detail)
        }
        if (value != null) Text(stringResource(value), Modifier.weight(1f), textAlign = TextAlign.End,
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Explanation(message: Int, reveal: Boolean = false) {
    val modifier = if (reveal) {
        val target = remember { BringIntoViewRequester() }
        LaunchedEffect(Unit) { target.bringIntoView() }
        Modifier.bringIntoViewRequester(target)
    } else Modifier
    Text(stringResource(message), modifier, style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SpeechPreferences(
    state: BackendState,
    connect: (ByteArray, String) -> Unit,
    disconnect: () -> Unit,
    unpair: () -> Unit
) {
    val providerName = stringResource(state.providerName)
    val issue = when (state.issue) {
        BridgeIssue.UNREACHABLE -> R.string.connection_failed
        BridgeIssue.INCOMPATIBLE -> R.string.bridge_old
        BridgeIssue.UNCONFIGURED -> R.string.bridge_missing
        BridgeIssue.CERTIFICATE -> R.string.bridge_certificate_error
        BridgeIssue.CODE -> R.string.bridge_code_error
        BridgeIssue.EXPIRED -> R.string.bridge_expired
        null -> null
    }
    Column(
        Modifier.fillMaxWidth().padding(vertical = SaathSize.medium),
        verticalArrangement = Arrangement.spacedBy(SaathSize.tiny)
    ) {
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SaathSize.small)
        ) {
            Text(
                if (state.connected) stringResource(R.string.voice_connected, providerName) else providerName,
                Modifier.weight(1f), style = MaterialTheme.typography.titleMedium
            )
            if (state.speechReady) Icon(Icons.Default.Check, null, tint = SaathInk.deepGreen)
        }
        if (state.speechReady) Explanation(if (state.connected) R.string.sarvam_privacy else R.string.voice_explanation)
        if (issue != null) {
            Text(stringResource(issue), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
    }
    if (state.connected || state.connecting) {
        PreferenceButton(R.string.btn_disconnect, disconnect)
    } else {
        var disclosureExpanded by rememberSaveable { mutableStateOf(false) }
        if (!state.speechReady) {
            if (disclosureExpanded) PreferenceButton(R.string.use_android, disconnect)
            else PrimaryAction(stringResource(R.string.use_android), disconnect)
        }
        Disclosure(stringResource(R.string.setup_sarvam), disclosureExpanded, { disclosureExpanded = !disclosureExpanded }) {
            Explanation(R.string.sarvam_privacy, reveal = true)
            PairingForm(remembered = state.paired, connect = connect)
        }
    }
    if (state.paired) {
        var forget by remember { mutableStateOf(false) }
        TextButton(onClick = { forget = true }, modifier = Modifier.fillMaxWidth().heightIn(min = SaathSize.touch).pressFeedback()) {
            Text(stringResource(R.string.btn_unpair), textAlign = TextAlign.Center)
        }
        if (forget) {
            DecisionDialog(
                title = R.string.forget_title, destructive = true,
                action = R.string.forget_confirm, dismiss = { forget = false },
                confirm = {
                    if (forget) {
                        forget = false
                        unpair()
                    }
                }
            ) {
                Text(stringResource(R.string.forget_explanation), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun PreferenceButton(label: Int, onClick: () -> Unit, enabled: Boolean = true) {
    val button = Modifier.fillMaxWidth().heightIn(min = SaathSize.touch)
    OutlinedButton(
        onClick = onClick, enabled = enabled,
        shape = CircleShape,
        modifier = if (enabled) button.pressFeedback() else button
    ) {
        Text(stringResource(label), textAlign = TextAlign.Center)
    }
}

@Preview(showBackground = true)
@Composable
private fun LanguagePreview() {
    SaathTheme { LanguageScreen(selected = Language.HINDI, back = {}, choose = {}) }
}

@Preview(showBackground = true)
@Composable
private fun SettingsPreview() {
    SaathTheme {
        SettingsScreen(
            state = BackendState(), back = {}, connect = { _, _ -> }, disconnect = {},
            unpair = {}, accessibility = {}, language = Language.HINDI, chooseLanguage = {}, contacts = {}
        )
    }
}

private suspend fun readCertificate(context: Context, uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
    try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(8193)
            var size = 0
            while (size < buffer.size) {
                val read = input.read(buffer, size, buffer.size - size)
                if (read <= 0) break
                size += read
            }
            buffer.copyOf(size).takeIf {
                size <= 8192 && it.decodeToString().startsWith("-----BEGIN CERTIFICATE-----")
            }
        }
    } catch (_: java.io.IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
}

@Composable
internal fun PairingForm(
    modifier: Modifier = Modifier,
    remembered: Boolean,
    connect: (ByteArray, String) -> Unit,
    read: suspend (Context, Uri) -> ByteArray? = ::readCertificate
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var certificate by remember { mutableStateOf<ByteArray?>(null) }
    var invalid by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    // A pairing code should not be restored from a saved instance state.
    var code by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        picking = false
        if (uri != null) {
            reading = true
            certificate = null
            invalid = false
            scope.launch {
                certificate = read(context, uri)
                invalid = certificate == null
                reading = false
            }
        }
    }
    fun canPair() = !picking && !reading && !invalid && (certificate != null || remembered) && code.length == 8
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SaathSize.medium)) {
        val status = when {
            reading -> R.string.bridge_reading
            invalid -> R.string.bridge_certificate_error
            certificate != null -> R.string.bridge_chosen
            remembered -> R.string.bridge_remembered
            else -> R.string.bridge_steps
        }
        Text(
            stringResource(status), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = if (invalid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
        PreferenceButton(
            label = if (certificate != null || remembered) R.string.bridge_change else R.string.bridge_choose,
            enabled = !picking && !reading,
            onClick = {
                if (!picking && !reading) {
                    picking = true
                    focus.clearFocus()
                    picker.launch(arrayOf("text/plain"))
                }
            }
        )
        Explanation(R.string.bridge_code_help)
        SaathField(
            value = code, onValueChange = { code = it.filter { digit -> digit in '0'..'9' }.take(8) },
            label = R.string.bridge_code,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
        )
        PrimaryAction(
            label = stringResource(R.string.connect_sarvam),
            enabled = canPair(),
            onClick = {
                if (canPair()) {
                    val submitted = code
                    code = ""
                    focus.clearFocus()
                    connect(certificate ?: byteArrayOf(), submitted)
                }
            }
        )
    }
}
