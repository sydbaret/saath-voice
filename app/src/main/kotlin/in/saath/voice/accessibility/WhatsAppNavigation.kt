package `in`.saath.voice.accessibility

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import androidx.annotation.MainThread
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.domain.command.CommandType
import `in`.saath.voice.domain.interaction.ContactNavigation
import `in`.saath.voice.domain.interaction.NavigationResult

/** Connects the current OS-bound service to one confirmed, time-limited request. */
@MainThread
class WhatsAppNavigation(private val config: SpeechConfiguration) : ContactNavigation {
    private val main = Handler(Looper.getMainLooper())
    private var service: AccessibilityService? = null
    private var active: WhatsAppNavigationFSM? = null
    private var checkScreen: Runnable? = null
    private val checkForeground = object : Runnable {
        override fun run() {
            val request = active ?: return
            // Other packages do not send us events. While navigating, observe only the
            // foreground package so leaving WhatsApp cannot resume a pending action later.
            val foreground = try {
                service?.rootInActiveWindow?.packageName?.toString()
            } catch (_: RuntimeException) {
                null
            }
            if (foreground != WhatsAppNavigationFSM.PACKAGE_NAME) request.screenChanged()
            else main.postDelayed(this, 500L)
        }
    }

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

    override fun navigate(action: CommandType, exactName: String, onResult: (NavigationResult) -> Unit): Runnable {
        val connected = service
        if (connected == null || active != null) {
            onResult(if (connected == null) NavigationResult.SERVICE_DISABLED else NavigationResult.UNAVAILABLE)
            return Runnable {}
        }

        val navigator = WhatsAppNavigator(connected)
        val request = WhatsAppNavigationFSM(navigator, exactName, action, main, config.whatsAppTimeoutMs.toLong()) {
            active = null
            checkScreen?.let(main::removeCallbacks)
            main.removeCallbacks(checkForeground)
            checkScreen = null
            onResult(it)
        }
        active = request
        checkScreen = Runnable {
            if (active === request) {
                try {
                    navigator.inspectScreen(request)
                    if (active === request && navigator.observedWhatsApp && !main.hasCallbacks(checkForeground)) {
                        main.postDelayed(checkForeground, 500L)
                    }
                } catch (_: RuntimeException) {
                    // An accessibility node or the service connection became invalid mid-action.
                    request.screenChanged()
                }
            }
        }
        request.start()
        onScreenChanged(connected)
        return Runnable { request.cancel() }
    }

    fun onScreenChanged(service: AccessibilityService) {
        if (this.service !== service) return
        val check = checkScreen ?: return
        // Let the query and its result rows settle. Always inspect the current window, not the event source.
        main.removeCallbacks(check)
        main.postDelayed(check, 300L)
    }
}
