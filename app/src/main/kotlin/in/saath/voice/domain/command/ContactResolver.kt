package `in`.saath.voice.domain.command

import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.ContactRepository
import java.text.Normalizer

class ResolutionResult(
    val matches: List<Contact>,
    val statusMessage: String,
    private val needsUserSelection: Boolean = false,
    private val needsTeach: Boolean = false,
    private val needsClarification: Boolean = false
) {
    fun needsUserSelection() = needsUserSelection
    fun needsTeach() = needsTeach
    fun needsClarification() = needsClarification
}

class ContactResolver {
    fun resolve(command: InterpretedCommand, repository: ContactRepository): ResolutionResult {
        val name = normalized(command.contactName)
        val relationship = normalized(command.relationship)
        if (command.isNegated || command.action == CommandType.CANCEL) {
            return ResolutionResult(emptyList(), "Cancelled.")
        }
        if (command.action == CommandType.UNKNOWN || (name.isEmpty() && relationship.isEmpty())) {
            return ResolutionResult(emptyList(), "Please clarify your request.", needsClarification = true)
        }

        val matches = repository.loadAll().filter { person ->
            val nameMatches = name.isEmpty() || matchesName(name, person)
            val relationshipMatches = relationship.isEmpty() ||
                person.relationships.split(',').any { related(it, relationship) }
            nameMatches && relationshipMatches
        }
        return when (matches.size) {
            0 -> ResolutionResult(matches, "No contact matched your request.", needsTeach = true)
            1 -> ResolutionResult(matches, "Contact resolved successfully.")
            else -> ResolutionResult(matches, "Multiple contacts match. Please select the intended person.",
                needsUserSelection = true)
        }
    }

    private fun matchesName(request: String, person: Contact): Boolean {
        val names = listOf(person.exactName, person.spokenName, person.hindiPronunciation,
            person.bengaliPronunciation) + person.nicknamesList
        return names.any {
            val name = normalized(it)
            name.isNotEmpty() && (name == request || request == name + "কে" ||
                (request.length >= 3 && name.contains(request)))
        }
    }

    private fun normalized(text: String?) = Normalizer.normalize(
        text.orEmpty().trim().lowercase().replace(SPACES, " "), Normalizer.Form.NFC
    )

    private fun related(value: String, request: String): Boolean {
        val label = normalized(value)
        return label == request || FAMILIES.any { label in it && request in it }
    }

    private companion object {
        val SPACES = Regex("\\s+")
        val FAMILIES = listOf(
            setOf("son", "बेटे", "बेटा", "beta", "bete", "ছেলে", "ছেলের"),
            setOf("daughter", "बेटी", "beti", "কন্যা", "মেয়ে"),
            setOf("mother", "माँ", "माता", "মা"),
            setOf("father", "पिता", "पिताजी", "বাবা", "পিতা"),
            setOf("brother", "भाई", "ভাই"), setOf("sister", "बहन", "বোন"),
            setOf("wife", "पत्नी", "স্ত্রী"), setOf("husband", "पति", "স্বামী"),
            setOf("friend", "मित्र", "दोस्त", "বন্ধু")
        )
    }
}
