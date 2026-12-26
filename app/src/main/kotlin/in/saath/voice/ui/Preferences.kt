package `in`.saath.voice.ui

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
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
import androidx.core.os.LocaleListCompat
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
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(it.code))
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
    get() = if (provider == "saaras") R.string.voice_provider_sarvam else R.string.voice_provider_android

internal class SettingsViewModel(private val backend: BackendConnectionManager) : ViewModel() {
    val state = backend.state
    fun connect() = backend.connect()
    fun disconnect() = backend.disconnect()
    fun unpair() = backend.unpair()
}

class SettingsActivity : AppCompatActivity() {
    private val model: SettingsViewModel by viewModel()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
    connect: () -> Unit,
    disconnect: () -> Unit,
    unpair: () -> Unit,
    accessibility: () -> Unit
) {
    Page(modifier, R.string.btn_settings, back) {
        Text(stringResource(R.string.voice_provider_label), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(state.providerName), color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.voice_explanation))
        if (state.failed) {
            Text(stringResource(R.string.connection_failed), color = MaterialTheme.colorScheme.error)
        }
        if (state.connected || state.connecting) {
            Text(stringResource(if (state.connecting) R.string.connecting else R.string.voice_connected))
            Button(onClick = disconnect, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.btn_disconnect)) }
        } else {
            Button(onClick = connect, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.connect_sarvam)) }
        }
        if (state.paired) TextButton(onClick = unpair) { Text(stringResource(R.string.btn_unpair)) }
        HorizontalDivider()
        Text(stringResource(R.string.accessibility_heading), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.accessibility_explanation))
        OutlinedButton(onClick = accessibility, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.accessibility_open))
        }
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
        SettingsScreen(state = BackendState(), back = {}, connect = {}, disconnect = {}, unpair = {}, accessibility = {})
    }
}
