package `in`.saath.voice.ui

import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import `in`.saath.voice.R
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val uiModule = module {
    viewModel { HomeViewModel(get(), get(), get(), get()) }
    viewModel { ContactsViewModel(get()) }
    viewModel {
        val saved = get<SavedStateHandle>()
        ContactEditorViewModel(saved[TeachAnotherNameActivity.EXTRA_CONTACT_ID], get(), get(), get(), saved)
    }
    viewModel { LanguageViewModel(get()) }
    viewModel { SettingsViewModel(get()) }
}

private val Light = lightColorScheme(
    primary = Color(0xFF006252), onPrimary = Color.White,
    primaryContainer = Color(0xFFD4F2E5), onPrimaryContainer = Color(0xFF003B32),
    secondary = Color(0xFF894122), secondaryContainer = Color(0xFFFFDFCA),
    onSecondaryContainer = Color(0xFF723417),
    background = Color(0xFFFAF9F4), onBackground = Color(0xFF132F2A),
    surface = Color(0xFFFAF9F4), onSurface = Color(0xFF132F2A),
    onSurfaceVariant = Color(0xFF48605A), surfaceContainer = Color(0xFFF0F1EA),
    surfaceContainerLow = Color.White, surfaceContainerHigh = Color(0xFFF4F4EC),
    outline = Color(0xFF687F76), outlineVariant = Color(0xFFCFDBD4)
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8EE1C6), onPrimary = Color(0xFF00382F),
    primaryContainer = Color(0xFF11463D), onPrimaryContainer = Color(0xFFBDF6E5),
    secondary = Color(0xFFFFB78D), secondaryContainer = Color(0xFF58331F),
    onSecondaryContainer = Color(0xFFFFDDC8),
    background = Color(0xFF0D1E1A), onBackground = Color(0xFFE4F1E8),
    surface = Color(0xFF0D1E1A), onSurface = Color(0xFFE4F1E8),
    onSurfaceVariant = Color(0xFFB3CCC4), surfaceContainer = Color(0xFF19332D),
    surfaceContainerLow = Color(0xFF172B26), surfaceContainerHigh = Color(0xFF213E37),
    outline = Color(0xFF95ABA3), outlineVariant = Color(0xFF36504A)
)

internal fun AppCompatActivity.render(screen: @Composable () -> Unit) {
    enableEdgeToEdge()
    setContent { SaathTheme(content = screen) }
}

@Composable
internal fun SaathTheme(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        shapes = Shapes(medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(24.dp))
    ) {
        Surface(modifier.fillMaxSize()) {
            Box(Modifier.safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.widthIn(max = 640.dp).fillMaxSize()) { content() }
            }
        }
    }
}

@Composable
internal fun PageHeader(modifier: Modifier = Modifier, title: Int, back: () -> Unit) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = back) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.ui_back))
        }
        Text(stringResource(title), Modifier.padding(start = 8.dp).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun Page(
    modifier: Modifier = Modifier,
    title: Int,
    back: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier) {
        PageHeader(title = title, back = back)
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp), content = content
        )
    }
}

@Composable
internal fun Notice(modifier: Modifier = Modifier, message: Int, retry: () -> Unit) {
    Column(
        modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer, MaterialTheme.shapes.medium)
            .padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(stringResource(message), color = MaterialTheme.colorScheme.onErrorContainer)
        Button(onClick = retry) { Text(stringResource(R.string.ui_retry)) }
    }
}

@Preview(showBackground = true)
@Composable
private fun PageAndNoticePreview() {
    SaathTheme {
        Page(title = R.string.title_contact_list, back = {}) {
            Notice(message = R.string.load_failed, retry = {})
        }
    }
}
