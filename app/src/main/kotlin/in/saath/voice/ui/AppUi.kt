package `in`.saath.voice.ui

import `in`.saath.voice.R
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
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

internal fun AppCompatActivity.render(screen: @Composable () -> Unit) {
    val clear = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
    enableEdgeToEdge(statusBarStyle = clear, navigationBarStyle = clear)
    setContent { SaathTheme(content = screen) }
}

@Composable
internal fun PageHeader(modifier: Modifier = Modifier, title: Int, back: () -> Unit) {
    Row(
        modifier.fillMaxWidth().padding(SaathSize.medium),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = back, modifier = Modifier.size(SaathSize.touch).pressFeedback()) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.ui_back))
        }
        Text(stringResource(title), Modifier.padding(start = SaathSize.medium).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable
internal fun Page(
    modifier: Modifier = Modifier,
    title: Int,
    back: () -> Unit,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    // In a short window the keyboard needs the header's space too. Keep the same
    // composition (and focused field) as the IME opens and closes.
    val height = LocalWindowInfo.current.containerSize.height
    val scrollHeader = with(LocalDensity.current) {
        height.toDp() < SaathSize.landscapeHeight || fontScale > 1.5f
    }
    // On a small phone the keyboard, title and pinned Save can leave room
    // for only one field. Return the title's space to the form while typing.
    val typing = footer != null && !scrollHeader && with(LocalDensity.current) {
        val keyboard = WindowInsets.ime.getBottom(this)
        keyboard > 0 && (height - keyboard).toDp() < 440.dp
    }
    val scroll = Modifier.verticalScroll(rememberScrollState())
    Column(if (scrollHeader) modifier.then(scroll) else modifier) {
        if (!typing) PageHeader(title = title, back = back)
        val body = if (scrollHeader) Modifier else Modifier.weight(1f).then(scroll)
        Column(
            Modifier.fillMaxWidth().then(body).padding(horizontal = SaathSize.gutter,
                vertical = if (typing) SaathSize.small else SaathSize.gutter),
            verticalArrangement = Arrangement.spacedBy(SaathSize.regular),
            content = content
        )
        if (footer != null) Box(Modifier.fillMaxWidth().padding(horizontal = SaathSize.gutter)
            .padding(top = SaathSize.small, bottom = if (typing) SaathSize.tiny else SaathSize.regular)) { footer() }
    }
}

@Composable
internal fun Notice(modifier: Modifier = Modifier, message: Int, retry: () -> Unit) {
    Column(
        modifier.fillMaxWidth().padding(vertical = SaathSize.regular), verticalArrangement = Arrangement.spacedBy(SaathSize.small)
    ) {
        Text(stringResource(message), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
        Button(onClick = retry, modifier = Modifier.heightIn(min = SaathSize.touch).pressFeedback()) { Text(stringResource(R.string.ui_retry)) }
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
