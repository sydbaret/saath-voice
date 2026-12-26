package `in`.saath.voice.domain.command

import `in`.saath.voice.domain.ContactRepository
import `in`.saath.voice.speech.SpeechResultListener

/** Match complete words so that "no" in "Nora" and "son" in "Jackson" are names. */
class CommandParser(
    private val repository: ContactRepository,
    vocabulary: CommandVocabulary
) {
    private val resolver = ContactResolver()
    private val platform = vocabulary.defaultPlatform.lowercase()
    private val phrases = buildList {
        fun addWords(words: Set<String>, type: CommandType? = null) {
            words.forEach { word ->
                val tokens = tokenize(word.lowercase())
                if (tokens.isNotEmpty()) add(Phrase(tokens, type))
            }
        }
        addWords(vocabulary.cancelKeywords, CommandType.CANCEL)
        addWords(vocabulary.videoCallKeywords, CommandType.VIDEO_CALL)
        addWords(vocabulary.voiceCallKeywords, CommandType.VOICE_CALL)
        addWords(vocabulary.callKeywords, CommandType.CALL)
        addWords(vocabulary.findKeywords, CommandType.FIND)
        addWords(vocabulary.openChatKeywords, CommandType.OPEN_CHAT)
        addWords(vocabulary.stopWords)
    }.sortedByDescending { it.words.size }
    private val negatives = vocabulary.negationKeywords.map { tokenize(it.lowercase()) }.filter { it.isNotEmpty() }
    private val relations = vocabulary.relationshipKeywords

    fun parse(rawInput: String?): InterpretedCommand {
        val text = rawInput.orEmpty()
        val words = tokenize(text)
        val lower = words.map { it.lowercase() }
        val names = mutableListOf<String>()
        val actions = mutableSetOf<CommandType>()
        var relationship: String? = null
        var negated = false
        var index = 0
        while (index < words.size) {
            val word = lower[index]
            val negative = negatives.firstOrNull { lower.matchesAt(index, it) }
            val phrase = phrases.firstOrNull { lower.matchesAt(index, it.words) }
            when {
                negative != null -> {
                    negated = true
                    index += negative.size
                }
                phrase != null -> {
                    phrase.action?.let(actions::add)
                    index += phrase.words.size
                }
                else -> {
                    if (word in relations) relationship = word
                    else if (word != platform) names.add(words[index])
                    index++
                }
            }
        }
        val action = when {
            CommandType.CANCEL in actions -> CommandType.CANCEL
            actions == setOf(CommandType.FIND, CommandType.OPEN_CHAT) -> CommandType.FIND
            else -> actions.singleOrNull() ?: CommandType.UNKNOWN
        }
        val actionable = action != CommandType.UNKNOWN && action != CommandType.CANCEL
        return InterpretedCommand(
            action, names.joinToString(" ").takeIf { actionable && it.isNotBlank() },
            relationship.takeIf { actionable }, negated || action == CommandType.CANCEL,
            platform.takeIf { it in lower }, text, languageOf(text)
        )
    }

    fun resolve(rawInput: String) = resolver.resolve(parse(rawInput), repository)

    fun handleVoiceInput(rawInput: String, listener: SpeechResultListener) {
        val command = parse(rawInput)
        if (command.isNegated) return listener.onResult("Cancelled.")
        if (command.action == CommandType.UNKNOWN) return listener.onError("Unknown command")
        val result = resolver.resolve(command, repository)
        val match = result.matches.singleOrNull() ?: return listener.onError(result.statusMessage)
        listener.onResult("Action: ${command.action}, resolved to: ${match.exactName}")
    }

    private fun List<String>.matchesAt(start: Int, phrase: List<String>) =
        start + phrase.size <= size && phrase.indices.all { this[start + it] == phrase[it] }

    private fun languageOf(input: String) = when {
        input.any { it in '\u0900'..'\u097f' } -> "hi"
        input.any { it in '\u0980'..'\u09ff' } -> "bn"
        input.any { it.isLetter() } -> "en"
        else -> "unknown"
    }

    private data class Phrase(val words: List<String>, val action: CommandType?)

    private companion object {
        val WORD = Regex("""[\p{L}\p{M}\p{N}]+(?:'[\p{L}\p{M}]+)*""")
        fun tokenize(input: String) = WORD.findAll(input.replace('’', '\'')).map { it.value }.toList()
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
