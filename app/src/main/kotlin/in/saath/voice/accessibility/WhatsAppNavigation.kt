package `in`.saath.voice.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import `in`.saath.voice.R
import `in`.saath.voice.domain.interaction.ConfirmedNavigation
import androidx.annotation.MainThread
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.domain.command.CommandType
import `in`.saath.voice.domain.interaction.ContactNavigation
import `in`.saath.voice.domain.interaction.ElapsedClock
import `in`.saath.voice.domain.interaction.NavigationResult

/** One explicit launch. The optional service can add guidance but cannot interact with a recipient. */
@MainThread
class WhatsAppNavigation @JvmOverloads constructor(
    private val config: SpeechConfiguration,
    private val context: Context? = null,
    private val clock: ElapsedClock = ElapsedClock(SystemClock::elapsedRealtime)
) : ContactNavigation {
    private val main = Handler(Looper.getMainLooper())
    private var service: AccessibilityService? = null
    private var active: WhatsAppNavigationFSM? = null
    private var checkScreen: Runnable? = null

    fun attach(service: AccessibilityService) {
        if (this.service !== service) active?.cancel()
        this.service = service
    }

    fun interrupt(service: AccessibilityService) {
        if (this.service === service) active?.cancel()
    }

    fun detach(service: AccessibilityService) {
        if (this.service !== service) return
        this.service = null
        active?.cancel()
    }

    override fun navigate(confirmed: ConfirmedNavigation, onResult: (NavigationResult) -> Unit): Runnable {
        if (!confirmed.valid()) {
            onResult(NavigationResult.CHANGED)
            return Runnable {}
        }
        val connected = service
        val launcher = context ?: connected
        if (launcher == null || active != null) {
            onResult(if (launcher == null) NavigationResult.SERVICE_DISABLED else NavigationResult.UNAVAILABLE)
            return Runnable {}
        }

        lateinit var request: WhatsAppNavigationFSM
        val navigator = WhatsAppNavigator(launcher, connected, confirmed) { active === request && request.isLive() }
        request = WhatsAppNavigationFSM(navigator, confirmed.contact.exactName, confirmed.action,
            main, config.whatsAppTimeoutMs.toLong(), clock) {
            active = null
            checkScreen?.let(main::removeCallbacks)
            checkScreen = null
            onResult(it)
        }
        active = request
        request.start()
        if (active === request) {
            // Short, non-identifying system text while WhatsApp is foreground. No overlay,
            // notification permission or additional (possibly paid) speech request.
            if (confirmed.valid()) showGuidance(confirmed.action)
            if (connected == null) {
                request.observe(if (confirmed.contact.whatsAppNumber == null) NavigationResult.HANDOFF
                    else NavigationResult.LINK_SENT)
            } else {
                checkScreen = Runnable {
                    if (active === request) {
                        try {
                            if (confirmed.valid()) navigator.inspectScreen(request) else request.screenChanged()
                            if (active === request) onScreenChanged(connected)
                        } catch (_: RuntimeException) {
                            request.screenChanged()
                        }
                    }
                }
                onScreenChanged(connected)
            }
        }
        return Runnable { request.cancel() }
    }

    private fun showGuidance(action: CommandType) {
        val app = context?.applicationContext ?: return
        val text = when (action) {
            CommandType.VOICE_CALL -> R.string.guide_voice
            CommandType.VIDEO_CALL -> R.string.guide_video
            else -> R.string.guide_chat
        }
        // A system restriction on background toasts must not retry a completed launch.
        try {
            Toast.makeText(app, text, Toast.LENGTH_LONG).show()
        } catch (_: RuntimeException) {
            // The full instructions remain in the confirmation and return panel.
        }
    }

    fun onScreenChanged(service: AccessibilityService) {
        if (this.service !== service) return
        val check = checkScreen ?: return
        // Never postpone an existing sample. A continuous stream of events cannot starve inspection.
        if (!main.hasCallbacks(check)) main.postDelayed(check, SAMPLE_MS)
    }

    private companion object {
        const val SAMPLE_MS = 250L
    }
}
