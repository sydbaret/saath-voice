package `in`.saath.voice.ui

import `in`.saath.voice.R
import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.icu.text.BreakIterator
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Bound decode size even for panoramas. ImageDecoder also applies the source orientation.
internal fun readImage(resolver: ContentResolver, uri: Uri, limit: Int): Bitmap? {
    if (uri.scheme != ContentResolver.SCHEME_CONTENT) return null
    return try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            val (w, h) = info.size.run { width to height }
            val longest = maxOf(w, h)
            if (longest > limit) decoder.setTargetSize(
                (w.toLong() * limit / longest).toInt().coerceAtLeast(1),
                (h.toLong() * limit / longest).toInt().coerceAtLeast(1)
            )
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } catch (_: IOException) { null }
    catch (_: SecurityException) { null }
    catch (_: IllegalArgumentException) { null }
}

@Composable
internal fun PortraitPicker(portrait: String?, enabled: Boolean, change: (String?) -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    val onChange by rememberUpdatedState(change)
    var reading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            reading = true
            val thumbnail = withContext(Dispatchers.IO) {
                readImage(resolver, uri, 192)?.let { image ->
                    val out = ByteArrayOutputStream()
                    if (image.compress(Bitmap.CompressFormat.JPEG, 85, out))
                        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP) else null
                }
            }
            reading = false
            failed = thumbnail == null
            if (thumbnail != null) onChange(thumbnail)
        }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(onClick = { picker.launch("image/*") }, enabled = enabled && !reading,
            modifier = Modifier.size(80.dp).background(SaathInk.mist, CircleShape)) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (portrait != null) PersonAvatar("", Modifier.fillMaxSize(), portrait)
                else Icon(Icons.Outlined.Person, null, Modifier.size(40.dp), tint = SaathInk.subtle)
                Icon(Icons.Default.Add, stringResource(R.string.portrait_label),
                    Modifier.align(Alignment.BottomEnd).padding(9.dp).size(24.dp)
                        .background(SaathInk.nearBlack, CircleShape).padding(3.dp), tint = SaathInk.mist)
            }
        }
        if (failed) Text(stringResource(R.string.photo_unreadable), color = MaterialTheme.colorScheme.error)
        if (portrait != null) TextButton(onClick = { change(null) }, enabled = enabled && !reading) {
            Text(stringResource(R.string.portrait_remove))
        }
    }
}

@Composable
internal fun PersonAvatar(name: String, modifier: Modifier = Modifier, portrait: String? = null) {
    val photo by key(portrait) {
        produceState<Bitmap?>(null) {
            if (portrait != null) value = withContext(Dispatchers.Default) {
                try {
                    val bytes = Base64.decode(portrait, Base64.NO_WRAP)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                } catch (_: IllegalArgumentException) { null }
            }
        }
    }
    BoxWithConstraints(
        modifier.size(SaathSize.touch).clip(CircleShape).background(SaathInk.mist).clearAndSetSemantics {},
        contentAlignment = Alignment.Center
    ) {
        val picture = photo
        if (picture != null) {
            Image(picture.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            val initial = remember(name) {
                val text = name.trim()
                if (text.isBlank()) "" else BreakIterator.getCharacterInstance().run {
                    setText(text)
                    text.take(next()).uppercase()
                }
            }
            Text(initial, color = SaathInk.deepGreen, maxLines = 1,
                style = if (maxWidth > 64.dp) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.titleLarge)
        }
    }
}
