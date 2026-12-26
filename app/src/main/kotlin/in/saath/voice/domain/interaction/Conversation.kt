package `in`.saath.voice.domain.interaction

import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.command.CommandType
import `in`.saath.voice.domain.command.InterpretedCommand

/** A choice is scoped to one displayed question. It is never an approval. */
data class ContactChoice(val id: String, val label: String, val number: String? = null, val portrait: String? = null)
data class PromptOptions(
    val revision: Long = 0,
    val actions: List<CommandType> = emptyList(),
    val people: List<ContactChoice> = emptyList(),
    val number: String? = null,
    // Presentation only. Touch replies still carry a revision and a choice, never an identity to authorize.
    val person: String? = null,
    val action: CommandType? = null,
    val multipleMatches: Boolean = false,
    val manual: Boolean = false,
    val portrait: String? = null
)

/** Parsed fields survive follow-ups. Authorization and provider state deliberately live elsewhere. */
internal data class Conversation(
    val action: CommandType = CommandType.UNKNOWN,
    val query: InterpretedCommand? = null,
    val candidates: List<Contact> = emptyList(),
    val person: Contact? = null
) {
    enum class Question { PERSON, CHOICE, ACTION, CALL_TYPE, CONFIRM }

    val question: Question get() = when {
        person == null && candidates.isNotEmpty() -> Question.CHOICE
        person == null -> Question.PERSON
        action == CommandType.UNKNOWN || action == CommandType.CANCEL -> Question.ACTION
        action == CommandType.CALL -> Question.CALL_TYPE
        else -> Question.CONFIRM
    }

    fun select(id: String): Conversation? {
        val choice = candidates.singleOrNull { it.id == id } ?: return null
        // An explicit numbered or tapped choice binds the ID, just like a directory tap.
        // Subsequent action changes must not re-interpret the partial search as a call.
        return copy(person = choice, query = null, candidates = emptyList())
    }

    fun withAction(type: CommandType): Conversation = copy(action = type)

    fun withMatches(command: InterpretedCommand, matches: List<Contact>) =
        copy(query = command, candidates = matches, person = matches.singleOrNull())

    fun availableActions() = when (question) {
        Question.CALL_TYPE -> listOf(CommandType.VOICE_CALL, CommandType.VIDEO_CALL)
        Question.CONFIRM, Question.ACTION -> listOf(
            CommandType.VOICE_CALL, CommandType.VIDEO_CALL, CommandType.OPEN_CHAT, CommandType.FIND
        ).filterNot { it == action }
        else -> emptyList()
    }
}
