package `in`.saath.voice.domain.command

import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.ContactRepository

/** Match complete words so that "no" in "Nora" and "son" in "Jackson" are names. */
class CommandParser(
    private val repository: ContactRepository,
    private val vocabulary: CommandVocabulary
) {
    private val resolver = ContactResolver()

    private data class Lexicon(
        val platform: String,
        val relations: Set<String>,
        val groups: List<Pair<Set<String>, CommandType?>>,
        val negatives: Set<String>
    ) {
        val phrases by lazy {
            groups.flatMap { (keywords, type) ->
                keywords.map { Phrase(tokenize(VoiceVocabulary.normalize(it)), type) }
            }.filter { it.words.isNotEmpty() }.sortedByDescending { it.words.size }
        }
        val negations by lazy {
            negatives.map { tokenize(VoiceVocabulary.normalize(it)) }.filter { it.isNotEmpty() }
        }
        private val compoundRelations by lazy {
            relations.filter { ' ' in it }.map { it.split(' ') }.sortedByDescending { it.size }
        }

        fun relationshipAt(words: List<String>, index: Int): String? {
            val compound = compoundRelations.firstOrNull { words.matchesAt(index, it) }
            if (compound != null) return compound.joinToString(" ")
            val word = words[index]
            return word.takeIf { VoiceVocabulary.relationshipBase(it, relations) != null }
        }
    }

    @Volatile private var cached: Lexicon? = null

    // Existing parsers must respect edited preferences without rebuilding every regex on each turn.
    private fun terms(): Lexicon {
        val latest = with(vocabulary) {
            val photoKeywords = setOf("photo", "तस्वीर", "फोटो", "ছবি")
            Lexicon(
                defaultPlatform.lowercase(),
                relationshipKeywords.mapTo(mutableSetOf(), VoiceVocabulary::normalize),
                listOf(
                    cancelKeywords to CommandType.CANCEL,
                    videoCallKeywords to CommandType.VIDEO_CALL,
                    voiceCallKeywords to CommandType.VOICE_CALL,
                    callKeywords to CommandType.CALL,
                    findKeywords to CommandType.FIND,
                    openChatKeywords to CommandType.OPEN_CHAT,
                    photoKeywords to CommandType.CHOOSE_PHOTO,
                    stopWords to null
                ), negationKeywords + (VoiceVocabulary.negative - cancelKeywords)
            )
        }
        return cached?.takeIf { it == latest } ?: latest.also { cached = it }
    }

    fun parse(rawInput: String?): InterpretedCommand = parse(rawInput.orEmpty(), recipientOnly = false)

    // Parse an alias as the recipient of an exact call, using the same vocabulary as voice input.
    fun resolveAlias(alias: String, contacts: List<Contact>): ResolutionResult =
        resolver.resolve(parse(alias, recipientOnly = true), contacts)

    // A stripped stop word or punctuation can make a new alias appear to work only
    // because another field currently supplies the match. It must survive a rename.
    internal fun canTeach(alias: String, id: String, contacts: List<Contact>): Boolean {
        val query = parse(alias, recipientOnly = true)
        val aliasOnly = Contact(alias, id = id)
        return resolver.resolve(query, listOf(aliasOnly)).outcome == Resolution.UNIQUE &&
            resolver.resolve(query, contacts).matches.singleOrNull()?.id == id
    }

    // A bare name is a field in a conversation, never an executable command.
    internal fun parseTurn(raw: String) = parse(raw, recipientOnly = false, keepRecipient = true)
    internal fun snapshot() = repository.loadAll()

    internal fun resolve(command: InterpretedCommand, contacts: List<Contact>, checkActive: () -> Unit) =
        resolver.resolve(command, contacts, checkActive)

    private fun parse(text: String, recipientOnly: Boolean, keepRecipient: Boolean = false): InterpretedCommand {
        val lexicon = terms()
        val words = tokenize(text)
        val lower = words.map(VoiceVocabulary::normalize)
        val names = mutableListOf<String>()
        val actions = mutableSetOf<CommandType>()
        var relationship: String? = null
        var negated = false
        var conflict = false
        var connector = false
        var index = 0
        while (index < words.size) {
            val word = lower[index]
            val negative = lexicon.negations.firstOrNull { lower.matchesAt(index, it) }
            val phrase = lexicon.phrases.firstOrNull { lower.matchesAt(index, it.words) }
            when {
                negative != null -> {
                    negated = true
                    index += negative.size
                }
                word in VoiceVocabulary.connectors -> {
                    connector = true
                    index++
                }
                phrase != null -> {
                    phrase.action?.let(actions::add)
                    index += phrase.words.size
                }
                else -> {
                    val term = lexicon.relationshipAt(lower, index)
                    if (term != null) {
                        if (relationship != null) conflict = true
                        relationship = term
                        index += 1 + term.count { it == ' ' }
                        // Speech engines also separate Bengali case markers with a space or hyphen.
                        if (lower.getOrNull(index) in VoiceVocabulary.caseMarkers) index++
                    } else {
                        if (word != lexicon.platform) names.add(words[index])
                        index++
                    }
                }
            }
        }
        val action = when {
            CommandType.CANCEL in actions -> CommandType.CANCEL
            recipientOnly -> if (actions.isEmpty()) CommandType.CALL else CommandType.UNKNOWN
            actions == setOf(CommandType.FIND, CommandType.OPEN_CHAT) -> CommandType.FIND
            actions == setOf(CommandType.CALL, CommandType.VOICE_CALL) -> CommandType.VOICE_CALL
            actions == setOf(CommandType.CALL, CommandType.VIDEO_CALL) -> CommandType.VIDEO_CALL
            CommandType.CHOOSE_PHOTO in actions -> CommandType.CHOOSE_PHOTO
            else -> actions.singleOrNull() ?: CommandType.UNKNOWN
        }
        val actionable = (keepRecipient && actions.isEmpty()) || (action != CommandType.UNKNOWN && action != CommandType.CANCEL)
        return InterpretedCommand(
            action, names.joinToString(" ").takeIf { actionable && it.isNotBlank() && !conflict && !connector },
            relationship.takeIf { actionable && !conflict && !connector }, negated || action == CommandType.CANCEL,
            lexicon.platform.takeIf { it in lower }, text, languageOf(text), conflict || connector
        )
    }

    fun resolve(command: InterpretedCommand) = resolver.resolve(command, repository)
    fun resolve(rawInput: String) = resolve(parse(rawInput))

    private fun languageOf(input: String) = when {
        input.any { it in '\u0980'..'\u09ff' } -> "as"
        input.any { it in '\u0900'..'\u097f' } -> "hi"
        input.any { it in '\u0980'..'\u09ff' } -> "bn"
        input.any { it in '\u0B80'..'\u0BFF' } -> "ta"
        input.any { it in '\u0C00'..'\u0C7F' } -> "te"
        input.any { it in '\u0C80'..'\u0CFF' } -> "kn"
        input.any { it in '\u0B00'..'\u0B7F' } -> "or"
        input.any { it in '\u0D00'..'\u0D7F' } -> "ml"
        input.any { it in '\u0A00'..'\u0A7F' } -> "pa"
        input.any { it.isLetter() } -> "en"
        else -> "unknown"
    }

    private data class Phrase(val words: List<String>, val action: CommandType?)

    private companion object {
        val WORD = Regex("""[\p{L}\p{M}\p{N}]+(?:'[\p{L}\p{M}]+)*""")
        fun List<String>.matchesAt(start: Int, phrase: List<String>) =
            start + phrase.size <= size && phrase.indices.all { this[start + it] == phrase[it] }
        fun tokenize(input: String) = WORD.findAll(Contact.canonicalText(input))
            .map { it.value }.toList()
    }
}

interface CommandVocabulary {
    val defaultPlatform: String
    val stopWords: Set<String>
    val findKeywords: Set<String>
    val openChatKeywords: Set<String>
    val callKeywords: Set<String>
    val voiceCallKeywords: Set<String>
    val videoCallKeywords: Set<String>
    val cancelKeywords: Set<String>
    val relationshipKeywords: Set<String>
    val negationKeywords: Set<String>
}
