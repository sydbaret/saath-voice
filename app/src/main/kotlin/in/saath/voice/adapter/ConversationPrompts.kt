package `in`.saath.voice.adapter

import android.content.Context
import `in`.saath.voice.R
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.command.CommandType
import `in`.saath.voice.domain.interaction.ContactChoice
import `in`.saath.voice.domain.interaction.Conversation
import `in`.saath.voice.domain.interaction.PromptOptions

/** The screen may show the reviewed number. Spoken prompts use its ending only. */
internal class ConversationPrompts(private val strings: Context, private val config: SpeechConfiguration) {
    fun question(draft: Conversation): String = when (draft.question) {
        Conversation.Question.PERSON -> askFor("recipient", R.string.voice_which_contact)
        Conversation.Question.CHOICE -> {
            val names = draft.candidates.take(3).mapIndexed { i, contact ->
                "${i + 1}. ${label(contact)}"
            }.joinToString(", ")
            strings.getString(R.string.voice_multiple_contacts) + " " + names
        }
        Conversation.Question.ACTION -> askFor("action", R.string.safety_which_action)
        Conversation.Question.CALL_TYPE -> strings.getString(R.string.call_type_question, label(checkNotNull(draft.person)))
        Conversation.Question.CONFIRM -> {
            val contact = checkNotNull(draft.person)
            val linked = contact.whatsAppNumber != null
            val message = when (draft.action) {
                CommandType.OPEN_CHAT -> if (linked) R.string.link_chat else R.string.safety_chat
                CommandType.FIND -> if (linked) R.string.link_find else R.string.safety_find
                CommandType.VOICE_CALL -> if (linked) R.string.link_voice else R.string.safety_voice
                CommandType.VIDEO_CALL -> if (linked) R.string.link_video else R.string.safety_video
                else -> error("Missing action")
            }
            strings.getString(message, label(contact))
        }
    }

    fun options(draft: Conversation, directory: List<Contact>, revision: Long): PromptOptions {
        val choices = when (draft.question) {
            Conversation.Question.CHOICE -> draft.candidates
            Conversation.Question.PERSON -> directory
            else -> emptyList()
        }
        val hints = directory.contactHints()
        fun displayName(contact: Contact): String {
            if (contact.whatsAppNumber != null) return contact.exactName
            val hint = hints[contact.id] ?: return label(contact)
            return "${contact.exactName}, ${hint.label(strings.resources)}"
        }
        return PromptOptions(
            revision, draft.availableActions(),
            choices.map { ContactChoice(it.id, displayName(it), it.whatsAppNumber, it.portrait) },
            number = draft.person?.whatsAppNumber,
            portrait = draft.person?.portrait,
            person = draft.person?.let(::displayName),
            action = draft.action,
            multipleMatches = draft.question == Conversation.Question.CHOICE
        )
    }

    private fun label(contact: Contact): String {
        val ending = contact.whatsAppNumber?.takeLast(4)?.toList()?.joinToString(" ")
        val detail = ending?.let { strings.getString(R.string.whatsapp_number_ending, it) }
            ?: contact.relationships.takeIf { it.isNotBlank() }
        return if (detail == null) contact.exactName else "${contact.exactName}, $detail"
    }

    private fun askFor(field: String, fallback: Int) =
        config.getClarificationTemplate(field, config.languageCode)?.takeIf { it.isNotBlank() }
            ?: strings.getString(fallback)
}
