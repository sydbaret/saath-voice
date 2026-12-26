package `in`.saath.voice.domain.command

import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.ContactRepository

enum class Resolution { UNKNOWN_COMMAND, CANCELLED, CLARIFY, NO_MATCH, UNIQUE, MULTIPLE }

class ResolutionResult(val matches: List<Contact>, val outcome: Resolution) {
    fun needsUserSelection() = outcome == Resolution.MULTIPLE
    fun needsTeach() = outcome == Resolution.NO_MATCH
    fun needsClarification() = outcome == Resolution.UNKNOWN_COMMAND || outcome == Resolution.CLARIFY
}

class ContactResolver {
    fun resolve(command: InterpretedCommand, repository: ContactRepository) =
        resolve(command, repository.loadAll())

    internal fun resolve(
        command: InterpretedCommand, contacts: List<Contact>, checkActive: () -> Unit = {}
    ): ResolutionResult {
        val name = Contact.normalized(command.contactName.orEmpty())
        val relationRaw = Contact.normalized(command.relationship.orEmpty())
        val relation = VoiceVocabulary.relation(relationRaw)
        if (command.isNegated || command.action == CommandType.CANCEL) {
            return ResolutionResult(emptyList(), Resolution.CANCELLED)
        }
        if (command.action == CommandType.UNKNOWN) {
            return ResolutionResult(emptyList(), Resolution.UNKNOWN_COMMAND)
        }
        if (command.conflictingRecipients || (name.isEmpty() && relation.isEmpty())) {
            return ResolutionResult(emptyList(), Resolution.CLARIFY)
        }
        // Unknown free-text relationships are explicit aliases.
        val allowPartial = command.action == CommandType.FIND && name.length >= 3
        val stem = name.removeSuffix("কে").trimEnd()
        var partial = false
        val matches = contacts.filter { person ->
            checkActive()
            val byName = name.isEmpty() || person.searchTerms.any {
                val containsName = name.length >= 3 && it.contains(name)
                if (containsName) partial = true
                it == name || it == stem || (allowPartial && containsName)
            } || name in person.relationTerms || stem in person.relationTerms
            val byRelation = relation.isEmpty() || person.matchesRelationship(relation, includeNames = name.isEmpty())
            byName && byRelation
        }
        val outcome = when (matches.size) {
            0 -> if (!allowPartial && partial) Resolution.CLARIFY else Resolution.NO_MATCH
            1 -> Resolution.UNIQUE
            else -> Resolution.MULTIPLE
        }
        return ResolutionResult(matches, outcome)
    }
}

internal fun Contact.matchesRelationship(key: String, includeNames: Boolean) =
    relationTerms.any { VoiceVocabulary.relation(it) == key } ||
        (includeNames && searchTerms.any { VoiceVocabulary.relation(it) == key })
