package `in`.saath.voice.domain.interaction

import androidx.annotation.StringRes
import `in`.saath.voice.R
import `in`.saath.voice.domain.command.CommandType

enum class NavigationResult(@get:StringRes val message: Int, val success: Boolean = false) {
    CHAT_OPENED(R.string.nav_opened, true),
    CALL_REQUESTED(R.string.nav_call_requested, true),
    SERVICE_DISABLED(R.string.nav_disabled),
    UNAVAILABLE(R.string.nav_unavailable),
    AMBIGUOUS(R.string.nav_ambiguous),
    NO_MATCH(R.string.nav_no_match),
    CHANGED(R.string.nav_changed),
    TIMEOUT(R.string.nav_timeout),
    CANCELLED(R.string.str_navigation_cancelled)
}

fun interface ContactNavigation {
    /** Start one confirmed request. The returned cancellation handle only affects this request. */
    fun navigate(action: CommandType, exactName: String, onResult: (NavigationResult) -> Unit): Runnable
}
