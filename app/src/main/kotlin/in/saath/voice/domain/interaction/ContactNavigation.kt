package `in`.saath.voice.domain.interaction

import `in`.saath.voice.domain.command.CommandType

enum class NavigationResult(val success: Boolean = false) {
    CHAT_OPENED(true), CALL_REQUESTED(true), HANDOFF(true), CHAT_LIST(true),
    SERVICE_DISABLED, UNAVAILABLE, AMBIGUOUS, NO_MATCH, CHANGED, TIMEOUT, CANCELLED, UNSUPPORTED, LOCKED
}

fun interface ContactNavigation {
    /** Start one confirmed request. The returned cancellation handle only affects this request. */
    fun navigate(action: CommandType, exactName: String, onResult: (NavigationResult) -> Unit): Runnable
}
