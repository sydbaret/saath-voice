package `in`.saath.voice.adapter

import androidx.annotation.StringRes
import `in`.saath.voice.R
import `in`.saath.voice.domain.interaction.NavigationResult

@get:StringRes
internal val NavigationResult.message: Int
    get() = when (this) {
        NavigationResult.LINK_SENT -> R.string.link_sent
        NavigationResult.NUMBER_VISIBLE -> R.string.number_visible
        NavigationResult.CHAT_OPENED -> R.string.nav_opened
        NavigationResult.CALL_REQUESTED -> R.string.nav_call_requested
        NavigationResult.SERVICE_DISABLED -> R.string.nav_disabled
        NavigationResult.UNAVAILABLE -> R.string.nav_unavailable
        NavigationResult.AMBIGUOUS -> R.string.nav_ambiguous
        NavigationResult.NO_MATCH -> R.string.nav_no_match
        NavigationResult.CHANGED -> R.string.nav_changed
        NavigationResult.TIMEOUT -> R.string.nav_timeout
        NavigationResult.CANCELLED -> R.string.str_navigation_cancelled
        NavigationResult.HANDOFF -> R.string.safety_handoff
        NavigationResult.CHAT_LIST -> R.string.safety_chats
        NavigationResult.UNSUPPORTED -> R.string.safety_unsupported
        NavigationResult.LOCKED -> R.string.safety_locked
    }
