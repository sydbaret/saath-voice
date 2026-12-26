package `in`.saath.voice.ui
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import `in`.saath.voice.R
import kotlinx.coroutines.launch
@Composable
internal fun DecisionDialog(
    title: Int,
    action: Int,
    dismiss: () -> Unit,
    confirm: () -> Unit,
    enabled: Boolean = true,
    destructive: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    Dialog(
        onDismissRequest = { if (enabled) dismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.widthIn(max = SaathSize.wideWidth).fillMaxWidth().padding(SaathSize.regular),
            shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow, contentColor = colors.onSurface
        ) {
            val scroll = rememberScrollState()
            Column(Modifier.padding(SaathSize.gutter), verticalArrangement = Arrangement.spacedBy(SaathSize.small)) {
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(scroll),
                    verticalArrangement = Arrangement.spacedBy(SaathSize.medium)
                ) {
                    Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    content()
                    PrimaryAction(
                        label = stringResource(action), onClick = confirm, enabled = enabled,
                        colors = if (destructive) ButtonDefaults.buttonColors(
                            containerColor = colors.error, contentColor = colors.onError
                        ) else ButtonDefaults.buttonColors()
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(SaathSize.small),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = dismiss, enabled = enabled,
                        modifier = Modifier.heightIn(min = SaathSize.touch).pressFeedback()
                    ) { Text(stringResource(R.string.btn_cancel), style = MaterialTheme.typography.titleMedium) }
                    if (scroll.maxValue in 1 until Int.MAX_VALUE) {
                        val more = scroll.canScrollForward
                        FilledTonalButton(
                            onClick = {
                                scope.launch {
                                    val next = scroll.value + (scroll.viewportSize * .85f).toInt()
                                    scroll.animateScrollTo(if (more) next.coerceAtMost(scroll.maxValue) else 0)
                                }
                            },
                            modifier = Modifier.heightIn(min = SaathSize.touch).pressFeedback(),
                            contentPadding = PaddingValues(SaathSize.small)
                        ) {
                            Text(stringResource(if (more) R.string.review_more else R.string.review_top),
                                Modifier.weight(1f, fill = false), textAlign = TextAlign.Center)
                            Icon(Icons.Default.KeyboardArrowDown, null, Modifier.rotate(if (more) 0f else 180f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ReviewFooter(scroll: ScrollState, dismiss: () -> Unit, enabled: Boolean = true) {
    val scope = rememberCoroutineScope()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SaathSize.small)) {
        val button = Modifier.weight(1f).heightIn(min = SaathSize.touch)
        TextButton(
            onClick = dismiss, enabled = enabled, modifier = if (enabled) button.pressFeedback() else button,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
        ) { Text(stringResource(R.string.btn_cancel), style = MaterialTheme.typography.titleMedium) }
        if (scroll.maxValue in 1 until Int.MAX_VALUE) {
            val more = scroll.canScrollForward
            FilledTonalButton(
                onClick = {
                    scope.launch {
                        val next = scroll.value + (scroll.viewportSize * .85f).toInt()
                        scroll.animateScrollTo(if (more) next.coerceAtMost(scroll.maxValue) else 0)
                    }
                },
                modifier = button.pressFeedback(), contentPadding = PaddingValues(SaathSize.small)
            ) {
                Text(stringResource(if (more) R.string.review_more else R.string.review_top),
                    Modifier.weight(1f, fill = false), textAlign = TextAlign.Center)
                Icon(Icons.Default.KeyboardArrowDown, null, Modifier.rotate(if (more) 0f else 180f))
            }
        }
    }
}
