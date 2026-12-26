package `in`.saath.voice.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import `in`.saath.voice.backend.BridgeIssue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.os.Bundle
import android.provider.Settings
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.saath.voice.R
import `in`.saath.voice.backend.BackendConnectionManager
import `in`.saath.voice.backend.BackendState
import `in`.saath.voice.language.Language
import `in`.saath.voice.language.LanguageManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.koin.androidx.viewmodel.ext.android.viewModel

internal val Language.label: Int
    get() = if (this == Language.BENGALI) R.string.language_bn else R.string.language_hi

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
private fun LanguageScreen(
    modifier: Modifier = Modifier,
    selected: Language,
    back: () -> Unit,
    choose: (Language) -> Unit
) {
    Page(modifier, R.string.btn_language, back) {
        Text(stringResource(R.string.choose_language), style = MaterialTheme.typography.titleLarge)
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Language.values().forEach { language ->
                val active = selected == language
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Row(
                        Modifier.fillMaxWidth().selectable(active, role = Role.RadioButton, onClick = { choose(language) })
                            .padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(language.label), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                        RadioButton(selected = active, onClick = null)
                    }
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        render {
            val state by model.state.collectAsStateWithLifecycle()
            SettingsScreen(
                state = state, back = ::finish, connect = model::connect,
                disconnect = model::disconnect, unpair = model::unpair,
                accessibility = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            )
        }
    }
}

@Composable
private fun SettingsScreen(
    modifier: Modifier = Modifier,
    state: BackendState,
    back: () -> Unit,
    connect: (ByteArray, String) -> Unit,
    disconnect: () -> Unit,
    unpair: () -> Unit,
    accessibility: () -> Unit
) {
    var showConsent by remember { mutableStateOf(false) }
    if (showConsent) {
        AlertDialog(
            onDismissRequest = { showConsent = false },
            title = { Text(stringResource(R.string.accessibility_heading)) },
            text = { Text(stringResource(R.string.accessibility_disclosure)) },
            confirmButton = {
                TextButton(onClick = { showConsent = false; accessibility() }) {
                    Text(stringResource(R.string.accessibility_continue))
                }
            },
            dismissButton = {
                TextButton(onClick = { showConsent = false }) { Text(stringResource(R.string.btn_cancel)) }
            }
        )
    }
    Page(modifier, R.string.btn_settings, back) {
        Text(stringResource(R.string.voice_provider_label), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(state.providerName), color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.voice_explanation))
        if (state.failed) {
            Text(stringResource(when (state.issue) {
                BridgeIssue.CODE -> R.string.bridge_code_error
                BridgeIssue.CERTIFICATE -> R.string.bridge_certificate_error
                BridgeIssue.UNCONFIGURED -> R.string.bridge_missing
                BridgeIssue.INCOMPATIBLE -> R.string.bridge_old
                BridgeIssue.EXPIRED -> R.string.bridge_expired
                else -> R.string.connection_failed
            }), color = MaterialTheme.colorScheme.error)
        }
        if (state.connected || state.connecting) {
            if (state.connected) Text(stringResource(R.string.voice_connected))
            Button(onClick = disconnect, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.btn_disconnect)) }
        } else {
            if (!state.speechReady) {
                OutlinedButton(onClick = disconnect, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.use_android))
                }
            }
            PairingForm(remembered = state.paired, connect = connect)
        }
        if (state.paired) TextButton(onClick = unpair) { Text(stringResource(R.string.btn_unpair)) }
        HorizontalDivider()
        Text(stringResource(R.string.accessibility_heading), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.accessibility_optional))
        OutlinedButton(onClick = { showConsent = true }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.accessibility_open))
        }
        HorizontalDivider()
        Text(stringResource(R.string.contact_storage_notice))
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
        SettingsScreen(state = BackendState(), back = {}, connect = { _, _ -> }, disconnect = {}, unpair = {}, accessibility = {})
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
    var certificate by remember { mutableStateOf<ByteArray?>(null) }
    var invalid by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    // A pairing code should not be restored from a saved instance state.
    var code by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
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
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.bridge_steps))
        OutlinedButton(enabled = !reading, onClick = { picker.launch(arrayOf("text/plain")) },
            modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (certificate != null || remembered) R.string.bridge_change else R.string.bridge_choose))
        }
        if (invalid) Text(stringResource(R.string.bridge_certificate_error), color = MaterialTheme.colorScheme.error)
        OutlinedTextField(
            value = code, onValueChange = { code = it.filter { digit -> digit in '0'..'9' }.take(8) },
            label = { Text(stringResource(R.string.bridge_code)) },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        Button(
            onClick = {
                if (!reading && !invalid) {
                    connect(certificate ?: byteArrayOf(), code)
                    code = ""
                }
            },
            enabled = !reading && !invalid && (certificate != null || remembered) && code.length == 8,
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.connect_sarvam)) }
    }
}
