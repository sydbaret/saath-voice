package `in`.saath.voice.ui

import android.Manifest
import android.content.Intent
import android.content.ActivityNotFoundException
import android.content.ClipData
import `in`.saath.voice.R
import `in`.saath.voice.domain.Contact
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.saath.voice.domain.interaction.canInteract
import `in`.saath.voice.domain.command.CommandType
import `in`.saath.voice.permission.PermissionManager
import org.koin.androidx.viewmodel.ext.android.viewModel

class MainActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_START_VOICE = "in.saath.voice.EXTRA_START_VOICE"
    }

    private val model: HomeViewModel by viewModel()
    private var pendingResult: Boolean? = null
    private var resumed = false
    private var interrupted = false
    private val microphone = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Runtime permission results can arrive before the activity is resumed.
        if (resumed) model.permissionResult(it, !canInteract()) else pendingResult = it
    }
    private val directory = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK && canInteract()) {
            result.data?.getStringExtra(ContactListActivity.PERSON_ID)?.let(model::touchSelectPerson)
        }
    }
    // Only an intentional trip to a picker can keep a pending photo review
    // through a pause. Neither result can itself approve or send anything.
    private var choosingPhoto = false
    private val recipient = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        choosingPhoto = false
        if (!canInteract()) model.dismissPhotoPreview()
        else if (result.resultCode == RESULT_OK && model.state.value.photoPreview != null) {
            result.data?.getStringExtra(ContactListActivity.PERSON_ID)?.let(model::changePhotoRecipient)
        }
    }
    private val photoPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        choosingPhoto = false
        if (!canInteract()) model.dismissPhotoPreview()
        else if (uri != null) model.onPhotoPicked(uri)
        else if (model.state.value.photoPreview?.uri == null) model.dismissPhotoPreview()
    }

    private fun pickPhoto() {
        if (choosingPhoto || model.state.value.photoPreview == null) return
        choosingPhoto = true
        try {
            photoPicker.launch(arrayOf("image/*"))
        } catch (_: ActivityNotFoundException) {
            choosingPhoto = false
            model.photoError(R.string.photo_unreadable)
        }
    }

    private fun share(preview: PhotoPreview) {
        val uri = preview.uri ?: return
        if (choosingPhoto || model.state.value.photoPreview !== preview) return
        if (!model.currentPhoto(preview)) return model.photoError(R.string.nav_changed)
        // WhatsApp supplies its own recipient chooser. Do not send the contact name as a caption.
        try {
            startActivity(photoIntent(uri))
            model.dismissPhotoPreview()
        } catch (_: ActivityNotFoundException) {
            model.photoError(R.string.nav_unavailable)
        } catch (_: SecurityException) {
            model.photoError(R.string.photo_revoked)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model.refreshLanguage()
        render {
            val state by model.state.collectAsStateWithLifecycle()
            val level = model.inputLevel.collectAsStateWithLifecycle()
            HomeScreen(state = state, event = ::handle, inputLevel = { level.value })
        }
        if (savedInstanceState != null || !canInteract()) intent.removeExtra(EXTRA_START_VOICE)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // A warm shortcut can pause and immediately resume this same activity.
        if (interrupted || !canInteract() || model.state.value.voice?.finished == false) intent.removeExtra(EXTRA_START_VOICE)
        setIntent(intent)
    }

    override fun onPostResume() {
        super.onPostResume()
        resumed = true
        interrupted = false
        val locked = !canInteract()
        pendingResult?.let { model.permissionResult(it, locked) }
        pendingResult = null
        model.returned()
        if (consumeVoiceShortcut(intent, locked)) handle(HomeEvent.Speak)
    }

    override fun onResume() {
        super.onResume()
        model.refreshLanguage()
    }

    override fun onPause() {
        resumed = false
        interrupted = model.state.value.voice?.finished == false
        if (interrupted || model.state.value.selectedPerson != null) model.foregroundLost(choosingPhoto)
        super.onPause()
    }

    override fun onStop() {
        pendingResult = null
        interrupted = false
        model.foregroundLost(choosingPhoto)
        super.onStop()
    }

    private fun handle(event: HomeEvent) {
        if (event != HomeEvent.Stop && (!resumed || !canInteract())) return model.dismiss()
        when (event) {
            HomeEvent.Language -> startActivity(Intent(this, LanguageSelectActivity::class.java))
            HomeEvent.Settings -> {
                if (model.state.value.voice?.finished == true) model.dismiss()
                directory.launch(Intent(this, SettingsActivity::class.java))
            }
            HomeEvent.Add -> {
                model.dismiss()
                startActivity(Intent(this, ContactSetupActivity::class.java))
            }
            HomeEvent.Find -> {
                // Cancel immediately, before the directory transition can race a late reply.
                model.dismiss()
                directory.launch(Intent(this, ContactListActivity::class.java)
                    .putExtra(ContactListActivity.PICK_CONTACT, true))
            }
            HomeEvent.PhotoPersonChanged -> {
                if (choosingPhoto || model.state.value.photoPreview == null) return
                choosingPhoto = true
                recipient.launch(Intent(this, ContactListActivity::class.java)
                    .putExtra(ContactListActivity.PICK_CONTACT, true)
                    .putExtra(ContactListActivity.CHANGE_RECIPIENT, true))
            }
            HomeEvent.Speak -> if (PermissionManager.hasRecordAudio(this)) model.start(true)
                else if (model.requestPermission()) microphone.launch(Manifest.permission.RECORD_AUDIO)
            is HomeEvent.Answer -> model.answer(event.revision, event.reply)
            HomeEvent.Retry -> {
                if (model.state.value.voice?.finished != true) return
                model.dismiss()
                handle(HomeEvent.Speak)
            }
            HomeEvent.Create -> {
                if (model.state.value.voice !is VoicePanel.Error) return
                model.dismiss()
                handle(HomeEvent.Add)
            }
            is HomeEvent.TouchSelectPhoto -> {
                if (model.touchSelectPhoto(event.person)) pickPhoto()
            }
            is HomeEvent.TouchSelectAction -> model.touchSelectAction(event.person, event.action)
            HomeEvent.TouchCancel -> model.touchCancel()
            HomeEvent.PhotoCancel -> model.dismissPhotoPreview()
            is HomeEvent.PhotoShare -> share(event.review)
            HomeEvent.PhotoChanged -> pickPhoto()
            HomeEvent.Stop -> model.dismiss()
            HomeEvent.Permissions -> {
                if (model.state.value.voice?.finished != true) return
                model.dismiss()
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
            }
        }
    }
}

internal fun photoIntent(uri: Uri) = Intent(Intent.ACTION_SEND).apply {
    type = "image/*"
    putExtra(Intent.EXTRA_STREAM, uri)
    clipData = ClipData.newRawUri(null, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    setPackage("com.whatsapp")
}

internal fun consumeVoiceShortcut(intent: Intent, locked: Boolean): Boolean {
    val requested = intent.getBooleanExtra(MainActivity.EXTRA_START_VOICE, false)
    intent.removeExtra(MainActivity.EXTRA_START_VOICE)
    return requested && !locked && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0
}

internal sealed interface HomeEvent {
    data object Language : HomeEvent
    data object Settings : HomeEvent
    data object Add : HomeEvent
    data object Find : HomeEvent
    data object Speak : HomeEvent
    data class Answer(val revision: Long, val reply: Reply) : HomeEvent
    data object Stop : HomeEvent
    data object Permissions : HomeEvent
    data object Retry : HomeEvent
    data object Create : HomeEvent
    data class TouchSelectAction(val person: Contact, val action: CommandType) : HomeEvent
    data class TouchSelectPhoto(val person: Contact) : HomeEvent
    data object TouchCancel : HomeEvent
    data object PhotoCancel : HomeEvent
    data class PhotoShare(val review: PhotoPreview) : HomeEvent
    data object PhotoChanged : HomeEvent
    data object PhotoPersonChanged : HomeEvent
}
