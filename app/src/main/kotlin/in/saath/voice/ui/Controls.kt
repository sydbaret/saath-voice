package `in`.saath.voice.ui

import `in`.saath.voice.R
import android.animation.ValueAnimator
import android.icu.text.BreakIterator
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState

@Composable
internal fun Brand() {
    Row(
        Modifier.padding(end = SaathSize.small), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SaathSize.small)
    ) {
        SaathMark()
        Text(stringResource(R.string.app_name), style = SaathWordmark)
    }
}

// Observe the gesture without consuming it. Click, scroll, focus and ripple stay with Material.
internal fun Modifier.pressFeedback(): Modifier = composed {
    if (!ValueAnimator.areAnimatorsEnabled()) return@composed this
    var down by remember { mutableStateOf(false) }
    val scale = animateFloatAsState(if (down) .975f else 1f, tween(100), label = "Press")
    this.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            down = true
            try {
                waitForUpOrCancellation(pass = PointerEventPass.Initial)
            } finally {
                down = false
            }
        }
    }.graphicsLayer { scaleX = scale.value; scaleY = scale.value }
}

@Composable
internal fun PrimaryAction(
    label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.buttonColors()
) {
    val button = modifier.fillMaxWidth().heightIn(min = SaathSize.action)
    Button(
        onClick = onClick, enabled = enabled, colors = colors, shape = MaterialTheme.shapes.medium,
        modifier = if (enabled) button.pressFeedback() else button,
        contentPadding = PaddingValues(horizontal = SaathSize.regular, vertical = SaathSize.medium)
    ) { Text(label, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center) }
}

@Composable
internal fun PersonAvatar(name: String, modifier: Modifier = Modifier) {
    val initial = remember(name) {
        val text = name.trim()
        if (text.isBlank()) "" else BreakIterator.getCharacterInstance().run {
            setText(text)
            text.take(next()).uppercase()
        }
    }
    Box(
        modifier.size(SaathSize.touch).background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center
    ) {
        Text(initial, color = MaterialTheme.colorScheme.onPrimaryContainer,
            style = MaterialTheme.typography.titleLarge, maxLines = 1)
    }
}

@Composable
internal fun Disclosure(
    title: String, expanded: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.animateContentSize(tween(160))) {
            DisclosureHeader(expanded, onToggle) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            }
            if (expanded) Column(
                Modifier.fillMaxWidth().padding(start = SaathSize.regular, end = SaathSize.regular, bottom = SaathSize.regular),
                verticalArrangement = Arrangement.spacedBy(SaathSize.medium), content = content
            )
        }
    }
}

@Composable
internal fun DisclosureHeader(
    expanded: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val status = stringResource(if (expanded) R.string.section_open else R.string.section_closed)
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, tween(160), label = "Chevron")
    Row(
        modifier.fillMaxWidth().heightIn(min = SaathSize.action)
            .semantics { stateDescription = status }.pressFeedback()
            .clickable(role = Role.Button, onClick = onToggle)
            .padding(SaathSize.medium),
        horizontalArrangement = Arrangement.spacedBy(SaathSize.small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        content()
        Icon(Icons.Default.KeyboardArrowDown, null, Modifier.rotate(rotation), tint = MaterialTheme.colorScheme.primary)
    }
}

// Only mounted after the recognizer signals readiness. The halo represents an open mic,
// never inferred input volume. A lifecycle pause immediately removes its frame subscription.
@Composable
internal fun ListeningCue(modifier: Modifier = Modifier) {
    val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    var visible by remember { mutableStateOf(false) }
    val radius = if (visible && state == Lifecycle.State.RESUMED && ValueAnimator.areAnimatorsEnabled()) {
        rememberInfiniteTransition(label = "Listening").animateFloat(
            .43f, .5f, infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "Mic halo"
        )
    } else null
    val halo = MaterialTheme.colorScheme.primaryContainer
    Box(modifier.size(SaathSize.route).onGloballyPositioned {
        visible = !it.boundsInWindow().isEmpty
    }.drawBehind {
        drawCircle(halo, radius = size.minDimension * (radius?.value ?: .47f))
        drawCircle(SaathInk.cobalt, radius = size.minDimension * .36f)
    }, contentAlignment = Alignment.Center) {
        HomeGlyph(HomeAction.Speak, Modifier.fillMaxSize(.38f), prominent = true)
    }
}

// Floating Material labels can overlap a previous field once an Indic label
// wraps onto two lines. Let that label participate in normal layout at large sizes.
@Composable
internal fun SaathField(
    value: String, onValueChange: (String) -> Unit, label: Int, modifier: Modifier = Modifier,
    enabled: Boolean = true, isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    leadingIcon: @Composable (() -> Unit)? = null, trailingIcon: @Composable (() -> Unit)? = null
) {
    val separate = LocalDensity.current.fontScale >= 1.3f
    val text = stringResource(label)
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SaathSize.tiny)) {
        if (separate) Text(text, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelLarge)
        OutlinedTextField(
            value, onValueChange,
            modifier = Modifier.fillMaxWidth().semantics { if (separate) contentDescription = text },
            label = if (separate) null else ({ Text(text) }),
            singleLine = true, enabled = enabled, isError = isError, shape = MaterialTheme.shapes.medium,
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = surface, focusedContainerColor = surface, errorContainerColor = surface
            ),
            keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
            visualTransformation = visualTransformation, leadingIcon = leadingIcon, trailingIcon = trailingIcon
        )
    }
}
