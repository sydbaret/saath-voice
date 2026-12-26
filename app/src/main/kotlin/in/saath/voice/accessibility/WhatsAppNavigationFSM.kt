package `in`.saath.voice.accessibility

import android.os.Handler
import android.os.SystemClock
import `in`.saath.voice.domain.interaction.ElapsedClock
import `in`.saath.voice.domain.command.CommandType
import `in`.saath.voice.domain.interaction.NavigationResult
import `in`.saath.voice.domain.search.SearchResultNode
import `in`.saath.voice.search.WhatsAppSearchResult
import `in`.saath.voice.search.WhatsAppSearchResultClassifier

interface AppLauncher {
    fun openApp(packageName: String): Boolean
}

/** Only a driver with independent identity evidence can implement this protocol. No live driver does. */
interface NavigationDriver : AppLauncher {
    fun findSearchControl(): Boolean
    fun enterSearchText(text: String): Boolean
    fun openChatForResult(result: WhatsAppSearchResult): Boolean
    fun verifyConversation(expectedName: String): Boolean
    fun requestCall(expectedName: String, video: Boolean): Boolean
}

/** A request advances only on evidence from the expected screen, never on a timer. */
class WhatsAppNavigationFSM @JvmOverloads constructor(
    private val navigator: AppLauncher,
    val targetName: String,
    private val action: CommandType,
    private val handler: Handler,
    private val timeoutMs: Long,
    private val clock: ElapsedClock = ElapsedClock(SystemClock::elapsedRealtime),
    private val onFinished: (NavigationResult) -> Unit
) {
    enum class NavigationState {
        IDLE, OPENING_WHATSAPP, SEARCHING, ENTERING_NAME, OPENING_CHAT,
        COMPLETED, CANCELLED, MANUAL_SELECTION
    }

    var state = NavigationState.IDLE
        private set
    var result: NavigationResult? = null
        private set
    val isCancelled get() = state == NavigationState.CANCELLED
    private val timeout = Runnable { finish(NavigationResult.TIMEOUT) }

    private var deadline = 0L

    internal fun isLive(): Boolean {
        if (result != null) return false
        if (clock.nowMs() < deadline) return true
        finish(NavigationResult.TIMEOUT)
        return false
    }

    internal fun observe(screen: NavigationResult) {
        if (state != NavigationState.OPENING_WHATSAPP || !isLive()) return
        if (screen == NavigationResult.CHAT_OPENED || screen == NavigationResult.CALL_REQUESTED) return screenChanged()
        finish(screen)
    }

    fun start() {
        if (state != NavigationState.IDLE) return
        if (targetName.isBlank() || action == CommandType.UNKNOWN || action == CommandType.CANCEL || action == CommandType.CALL) {
            return finish(NavigationResult.NO_MATCH)
        }
        state = NavigationState.OPENING_WHATSAPP
        deadline = clock.nowMs() + timeoutMs
        if (!isLive()) return
        handler.postDelayed(timeout, timeoutMs)
        if (!navigator.openApp(PACKAGE_NAME) && isLive()) {
            finish(if (navigator is WhatsAppNavigator && navigator.locked) NavigationResult.LOCKED
                else NavigationResult.UNAVAILABLE)
        }
    }

    fun cancel() = finish(NavigationResult.CANCELLED)
    fun screenChanged() = finish(NavigationResult.CHANGED)

    fun onWhatsAppLoaded() {
        if (state != NavigationState.OPENING_WHATSAPP || navigator !is NavigationDriver || !isLive()) return
        state = NavigationState.SEARCHING
        if (!navigator.findSearchControl()) screenChanged()
    }

    fun onSearchControlFound() {
        if (state != NavigationState.SEARCHING || navigator !is NavigationDriver || !isLive()) return
        state = NavigationState.ENTERING_NAME
        if (!navigator.enterSearchText(targetName)) screenChanged()
    }

    fun onSearchResultsReceived(nodes: List<SearchResultNode>) {
        if (state != NavigationState.ENTERING_NAME || navigator !is NavigationDriver || !isLive()) return
        val classification = WhatsAppSearchResultClassifier().classify(nodes)
        if (classification.results.isEmpty()) return finish(NavigationResult.NO_MATCH)
        if (!classification.hasReliableContactMatch()) return finish(NavigationResult.AMBIGUOUS)
        val match = classification.results.singleOrNull()
        if (match == null || !match.displayName.equals(targetName, ignoreCase = true)) {
            return finish(NavigationResult.NO_MATCH)
        }
        if (!isLive()) return
        state = NavigationState.OPENING_CHAT
        if (!navigator.openChatForResult(match)) screenChanged()
    }

    fun onChatOpened() {
        if (state != NavigationState.OPENING_CHAT || navigator !is NavigationDriver || !isLive()) return
        if (!navigator.verifyConversation(targetName)) return screenChanged()
        if (!isLive()) return
        when (action) {
            CommandType.OPEN_CHAT, CommandType.FIND -> finish(NavigationResult.CHAT_OPENED)
            CommandType.VOICE_CALL, CommandType.VIDEO_CALL -> {
                // Recheck the live conversation inside requestCall immediately before the tap.
                if (navigator.requestCall(targetName, action == CommandType.VIDEO_CALL)) {
                    finish(NavigationResult.CALL_REQUESTED)
                } else screenChanged()
            }
            else -> cancel()
        }
    }

    private fun finish(outcome: NavigationResult) {
        if (result != null) return
        result = outcome
        handler.removeCallbacks(timeout)
        state = when {
            outcome.success -> NavigationState.COMPLETED
            outcome == NavigationResult.CANCELLED || outcome == NavigationResult.TIMEOUT -> NavigationState.CANCELLED
            else -> NavigationState.MANUAL_SELECTION
        }
        onFinished(outcome)
    }

    companion object {
        const val PACKAGE_NAME = "com.whatsapp"
    }
}
