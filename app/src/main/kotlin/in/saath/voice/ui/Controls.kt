package `in`.saath.voice.ui

import `in`.saath.voice.R
import android.animation.ValueAnimator
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign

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
        onClick = onClick, enabled = enabled, colors = colors, shape = CircleShape,
        modifier = if (enabled) button.pressFeedback() else button,
        contentPadding = PaddingValues(horizontal = SaathSize.regular, vertical = SaathSize.medium)
    ) { Text(label, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center) }
}

@Composable
internal fun Disclosure(
    title: String, expanded: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier.fillMaxWidth().animateContentSize(tween(180))) {
        DisclosureHeader(expanded, onToggle) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        }
        if (expanded) Column(
            Modifier.fillMaxWidth().padding(bottom = SaathSize.regular),
            verticalArrangement = Arrangement.spacedBy(SaathSize.medium), content = content
        )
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
            .padding(vertical = SaathSize.small),
        horizontalArrangement = Arrangement.spacedBy(SaathSize.small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        content()
        Icon(Icons.Default.KeyboardArrowDown, null, Modifier.rotate(rotation), tint = SaathInk.subtle)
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
    val search = label == R.string.search_hint
    val text = stringResource(label)
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SaathSize.tiny)) {
        if (!search) Text(text, Modifier.clearAndSetSemantics {}, color = SaathInk.subtle,
            style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(
            value, onValueChange,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = text },
            placeholder = if (search) ({ Text(text, style = MaterialTheme.typography.bodyMedium) }) else null,
            singleLine = true, enabled = enabled, isError = isError, shape = if (search) CircleShape else MaterialTheme.shapes.medium,
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent, focusedBorderColor = SaathInk.deepGreen,
                unfocusedContainerColor = surface, focusedContainerColor = surface, errorContainerColor = surface
            ),
            keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
            visualTransformation = visualTransformation, leadingIcon = leadingIcon, trailingIcon = trailingIcon
        )
    }
}
