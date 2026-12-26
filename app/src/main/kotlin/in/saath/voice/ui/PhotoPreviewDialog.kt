package `in`.saath.voice.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.net.Uri
import `in`.saath.voice.R
import `in`.saath.voice.domain.Contact

@Composable
internal fun PhotoPreviewDialog(
    person: Contact,
    uri: Uri?,
    onChangePhoto: () -> Unit,
    onChangePerson: () -> Unit,
    onContinue: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = modifier.fillMaxWidth().padding(SaathSize.regular),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            Column(
                modifier = Modifier.padding(SaathSize.gutter),
                verticalArrangement = Arrangement.spacedBy(SaathSize.medium)
            ) {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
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
                if (uri != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Text(stringResource(R.string.photo_preview_uri), style = MaterialTheme.typography.labelSmall)
                    }
                } else {
                    Text(stringResource(R.string.photo_missing), style = MaterialTheme.typography.bodySmall)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(SaathSize.small),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onChangePerson,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.photo_change_person))
                    }
                    OutlinedButton(
                        onClick = onChangePhoto,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.photo_change_photo))
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(SaathSize.small),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(
                        onClick = onCancel,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.photo_cancel))
                    }
                    Button(
                        onClick = onContinue,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.photo_continue))
                    }
                }
            }
        }
    }
}
