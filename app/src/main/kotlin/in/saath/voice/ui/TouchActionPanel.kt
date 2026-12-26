package `in`.saath.voice.ui

import `in`.saath.voice.R
import `in`.saath.voice.domain.command.CommandType
import `in`.saath.voice.domain.Contact
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.res.stringResource

@Composable
internal fun TouchActionPanel(
    person: Contact,
    onAction: (CommandType) -> Unit,
    onCancel: () -> Unit,
    onLanguage: () -> Unit = {}
) {
    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier.size(48.dp).background(
                        MaterialTheme.colorScheme.primaryContainer,
                        CircleShape
                    ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        person.exactName[0].toString(),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Text(person.exactName, style = MaterialTheme.typography.titleLarge)
                person.whatsAppNumber?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    listOf(
                        CommandType.OPEN_CHAT,
                        CommandType.VOICE_CALL,
                        CommandType.VIDEO_CALL
                    ).forEach { type ->
                        val label = when (type) {
                            CommandType.OPEN_CHAT -> stringResource(R.string.choose_chat)
                            CommandType.VOICE_CALL -> stringResource(R.string.choose_voice)
                            CommandType.VIDEO_CALL -> stringResource(R.string.choose_video)
                            else -> ""
                        }
                        FilledTonalButton(
                            onClick = { onAction(type) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Text(label)
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(
                        onClick = { onAction(CommandType.CHOOSE_PHOTO) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.photo_choose))
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(
                        onClick = onLanguage,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.btn_language))
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(
                        onClick = onCancel,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.btn_cancel))
                    }
                }
            }
        }
    }
}
