package `in`.saath.voice.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.saath.voice.domain.interaction.canInteract
import `in`.saath.voice.domain.Contact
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
    private val photoPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null && canInteract()) {
            model.onPhotoPicked(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch { model.loadContacts() }
        model.refreshLanguage()
        render {
            val state by model.state.collectAsStateWithLifecycle()
            HomeScreen(state = state, event = ::handle)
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
        if (interrupted) model.foregroundLost()
        super.onPause()
    }

    override fun onStop() {
        pendingResult = null
        interrupted = false
        model.foregroundLost()
        super.onStop()
    }

    private fun handle(event: HomeEvent) {
        if (event != HomeEvent.Stop && (!resumed || !canInteract())) return model.dismiss()
        when (event) {
            HomeEvent.Language -> startActivity(Intent(this, LanguageSelectActivity::class.java))
            HomeEvent.Settings -> {
                if (model.state.value.voice?.finished == true) model.dismiss()
                startActivity(Intent(this, SettingsActivity::class.java))
            }
            HomeEvent.Add -> startActivity(Intent(this, ContactSetupActivity::class.java))
            HomeEvent.Find -> startActivity(Intent(this, ContactListActivity::class.java))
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
            is HomeEvent.TouchSelectPerson -> model.touchSelectPerson(event.personId)
            is HomeEvent.TouchSelectAction -> model.touchSelectAction(event.action)
            is HomeEvent.TouchSelectPhoto -> {
                model.touchSelectPhoto(event.personId)
                if (model.state.value.selectedPerson != null && canInteract()) {
                    photoPicker.launch(arrayOf("image/*"))
                }
            }
            is HomeEvent.TouchSelectAction -> model.touchSelectAction(event.action)
            HomeEvent.TouchConfirm -> model.touchConfirm()
            HomeEvent.TouchCancel -> model.touchCancel()
            HomeEvent.PhotoCancel -> model.dismissPhotoPreview()
            HomeEvent.PhotoShare -> {
                val preview = model.state.value.photoPreview
                if (preview != null && canInteract()) {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "image/*"
                        putExtra(Intent.EXTRA_STREAM, preview.uri)
                        putExtra(Intent.EXTRA_TEXT, "Sharing with ${preview.person.exactName}")
                        setPackage("com.whatsapp")
                    }
                    startActivity(intent)
                }
            }
            HomeEvent.PhotoChanged -> model.dismissPhotoPreview()
            HomeEvent.PhotoPersonChanged -> model.dismissPhotoPreview()
            HomeEvent.Stop -> model.dismiss()
            HomeEvent.Permissions -> {
                if (model.state.value.voice?.finished != true) return
                model.dismiss()
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
            }
        }
    }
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
    data class TouchSelectPerson(val personId: String) : HomeEvent
    data class TouchSelectAction(val action: CommandType) : HomeEvent
    data class TouchSelectPhoto(val personId: String) : HomeEvent
    data object TouchConfirm : HomeEvent
    data object TouchCancel : HomeEvent
    data object PhotoCancel : HomeEvent
    data object PhotoShare : HomeEvent
    data object PhotoChanged : HomeEvent
    data object PhotoPersonChanged : HomeEvent
}
