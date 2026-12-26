package `in`.saath.voice.accessibility

import android.os.Handler
import `in`.saath.voice.domain.command.CommandType
import `in`.saath.voice.domain.interaction.NavigationResult
import `in`.saath.voice.domain.search.SearchResultNode
import `in`.saath.voice.search.WhatsAppSearchResult
import `in`.saath.voice.search.WhatsAppSearchResultClassifier

interface NavigationDriver {
    fun openApp(packageName: String): Boolean
    fun findSearchControl(): Boolean
    fun enterSearchText(text: String): Boolean
    fun openChatForResult(result: WhatsAppSearchResult): Boolean
    fun verifyConversation(expectedName: String): Boolean
    fun requestCall(expectedName: String, video: Boolean): Boolean
}

/** A request advances only on evidence from the expected screen, never on a timer. */
class WhatsAppNavigationFSM(
    private val navigator: NavigationDriver,
    val targetName: String,
    private val action: CommandType,
    private val handler: Handler,
    private val timeoutMs: Long,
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

    fun start() {
        if (state != NavigationState.IDLE) return
        if (targetName.isBlank() || action == CommandType.UNKNOWN || action == CommandType.CANCEL) {
            return finish(NavigationResult.NO_MATCH)
        }
        state = NavigationState.OPENING_WHATSAPP
        handler.postDelayed(timeout, timeoutMs)
        if (!navigator.openApp(PACKAGE_NAME)) finish(NavigationResult.UNAVAILABLE)
    }

    fun cancel() = finish(NavigationResult.CANCELLED)
    fun screenChanged() = finish(NavigationResult.CHANGED)

    fun onWhatsAppLoaded() {
        if (state != NavigationState.OPENING_WHATSAPP) return
        state = NavigationState.SEARCHING
        if (!navigator.findSearchControl()) screenChanged()
    }

    fun onSearchControlFound() {
        if (state != NavigationState.SEARCHING) return
        state = NavigationState.ENTERING_NAME
        if (!navigator.enterSearchText(targetName)) screenChanged()
    }

    fun onSearchResultsReceived(nodes: List<SearchResultNode>) {
        if (state != NavigationState.ENTERING_NAME) return
        val classification = WhatsAppSearchResultClassifier().classify(nodes)
        if (!classification.hasReliableContactMatch()) return finish(NavigationResult.AMBIGUOUS)
        val match = classification.results.singleOrNull()
        if (match == null || !match.displayName.equals(targetName, ignoreCase = true)) {
            return finish(NavigationResult.NO_MATCH)
        }
        state = NavigationState.OPENING_CHAT
        if (!navigator.openChatForResult(match)) screenChanged()
    }

    fun onChatOpened() {
        if (state != NavigationState.OPENING_CHAT) return
        if (!navigator.verifyConversation(targetName)) return screenChanged()
        when (action) {
            CommandType.OPEN_CHAT, CommandType.FIND -> finish(NavigationResult.CHAT_OPENED)
            CommandType.CALL, CommandType.VOICE_CALL, CommandType.VIDEO_CALL -> {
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
