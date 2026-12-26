package `in`.saath.voice.ui

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import `in`.saath.voice.R
import `in`.saath.voice.domain.Contact
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun PhotoPreviewDialog(
    person: Contact, detail: String? = null, uri: Uri?, error: Int?,
    onChangePhoto: () -> Unit, onChangePerson: () -> Unit,
    onContinue: () -> Unit, onCancel: () -> Unit
) {
    ReviewScreen(onCancel) {
        val resolver = LocalContext.current.contentResolver
        var loading by remember(uri) { mutableStateOf(uri != null) }
        val photo by key(uri) {
            produceState<androidx.compose.ui.graphics.ImageBitmap?>(null) {
                if (uri != null) {
                    value = withContext(Dispatchers.IO) { readImage(resolver, uri, 1280)?.asImageBitmap() }
                    loading = false
                }
            }
        }
        val scroll = rememberScrollState()
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                PersonAvatar(person.exactName, portrait = person.portrait)
                Column(Modifier.weight(1f)) {
                    Text(person.exactName, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    (person.whatsAppNumber ?: detail)?.let { Text(it, color = SaathInk.subtle) }
                }
            }
            val image = photo
            when {
                image != null -> Image(image, stringResource(R.string.photo_preview_title),
                    Modifier.heightIn(max = 340.dp).widthIn(max = 400.dp).clip(MaterialTheme.shapes.large))
                loading -> CircularProgressIndicator()
                else -> Text(stringResource(if (uri == null) R.string.photo_missing else R.string.photo_unreadable))
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton(onClick = onChangePerson, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.photo_change_person))
                }
                TextButton(onClick = onChangePhoto, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.photo_change_photo))
                }
            }
            if (error != null) {
                Text(stringResource(error), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.error)
            }
            if (image != null) {
                Text(stringResource(R.string.photo_verify), textAlign = TextAlign.Center,
                    color = SaathInk.subtle, style = MaterialTheme.typography.bodyMedium)
            }
            PrimaryAction(stringResource(R.string.photo_continue), onContinue,
                enabled = image != null && error != R.string.nav_changed && error != R.string.photo_revoked)
        }
        ReviewFooter(scroll, onCancel)
    }
}
