package `in`.saath.voice.domain.interaction

import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.command.CommandType

enum class NavigationResult(val success: Boolean = false) {
    // CHAT_OPENED and CALL_REQUESTED are possible only in the independently verified driver fixture.
    CHAT_OPENED(true), CALL_REQUESTED(true),
    HANDOFF(true), CHAT_LIST(true), LINK_SENT(true), NUMBER_VISIBLE(true),
    SERVICE_DISABLED, UNAVAILABLE, AMBIGUOUS, NO_MATCH, CHANGED, TIMEOUT, CANCELLED, UNSUPPORTED, LOCKED
}

/** One-use permission to dispatch an intent, never to dial. Accessed only on the main thread. */
class ConfirmedNavigation internal constructor(
    val action: CommandType,
    val contact: Contact,
    private val stillCurrent: () -> Boolean
) {
    private var used = false

    internal fun valid() = contact.id.isNotBlank() && contact.exactName.isNotBlank() &&
        (contact.whatsAppNumber == null || Contact.isValidWhatsAppNumber(contact.whatsAppNumber)) &&
        when (action) {
            CommandType.VOICE_CALL, CommandType.VIDEO_CALL, CommandType.FIND, CommandType.OPEN_CHAT -> stillCurrent()
            else -> false
        }

    internal fun consume(): Boolean {
        if (used || !valid()) return false
        used = true
        return true
    }
}

fun interface ContactNavigation {
    /** The returned cancellation handle only affects this request. */
    fun navigate(confirmed: ConfirmedNavigation, onResult: (NavigationResult) -> Unit): Runnable
}
