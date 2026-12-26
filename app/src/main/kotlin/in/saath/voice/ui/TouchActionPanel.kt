package `in`.saath.voice.ui

import `in`.saath.voice.R
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.command.CommandType
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

@Composable
internal fun TouchActionPanel(person: Contact, detail: String? = null, onAction: (CommandType) -> Unit, onCancel: () -> Unit, onLanguage: () -> Unit) {
    ReviewScreen(onCancel) {
        TextButton(onClick = onLanguage, modifier = Modifier.align(Alignment.Start).heightIn(min = 48.dp)) {
            Text(stringResource(R.string.btn_language), color = SaathInk.subtle)
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            Identity(person.exactName, person.whatsAppNumber ?: detail, person.portrait)
            Spacer(Modifier.height(36.dp))
            listOf(CommandType.VOICE_CALL, CommandType.VIDEO_CALL, CommandType.OPEN_CHAT, CommandType.CHOOSE_PHOTO)
                .forEach { type -> ActionRow(type) { onAction(type) } }
        }
        ExitButton(R.string.btn_cancel, onCancel)
    }
}

@Composable
internal fun ActionRow(action: CommandType, enabled: Boolean = true, click: () -> Unit) {
    val label = action.label() ?: return
    Surface(onClick = click, enabled = enabled, modifier = Modifier.fillMaxWidth().pressFeedback()
        .semantics { role = Role.Button }, shape = MaterialTheme.shapes.medium) {
        Row(Modifier.heightIn(min = 64.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            ActionIcon(action)
            Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = SaathInk.subtle)
        }
    }
}

@Composable
internal fun ActionIcon(type: CommandType) {
    val color = LocalContentColor.current
    when (type) {
        CommandType.VOICE_CALL -> Icon(Icons.Outlined.Call, null)
        CommandType.FIND -> Icon(Icons.Default.Search, null)
        else -> Canvas(Modifier.size(24.dp)) {
            scale(size.minDimension / 24f, pivot = Offset.Zero) {
                val pen = Stroke(1.85f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                when (type) {
                    CommandType.VIDEO_CALL -> {
                        drawRoundRect(color, Offset(2f, 5f), Size(13f, 14f), CornerRadius(3f), style = pen)
                        drawPath(Path().apply {
                            moveTo(15f, 10f); lineTo(22f, 6f); lineTo(22f, 18f); lineTo(15f, 14f)
                        }, color, style = pen)
                    }
                    CommandType.CHOOSE_PHOTO -> {
                        drawRoundRect(color, Offset(3f, 3f), Size(18f, 18f), CornerRadius(3f), style = pen)
                        drawCircle(color, 1.7f, Offset(8f, 8f))
                        drawPath(Path().apply {
                            moveTo(4f, 18f); lineTo(9f, 13f); lineTo(12f, 16f); lineTo(17f, 11f); lineTo(21f, 15f)
                        }, color, style = pen)
                    }
                    else -> drawPath(Path().apply {
                        moveTo(3f, 21f); lineTo(3f, 7f); quadraticTo(3f, 4f, 6f, 4f)
                        lineTo(18f, 4f); quadraticTo(21f, 4f, 21f, 7f); lineTo(21f, 14f)
                        quadraticTo(21f, 17f, 18f, 17f); lineTo(8f, 17f); close()
                    }, color, style = pen)
                }
            }
        }
    }
}
