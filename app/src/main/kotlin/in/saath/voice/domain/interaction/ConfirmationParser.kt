package `in`.saath.voice.domain.interaction

import `in`.saath.voice.domain.command.VoiceVocabulary

internal object ConfirmationParser {
    enum class Answer { CONFIRMED, CANCELLED, AMBIGUOUS }
    private val separators = Regex("""[\s.,!?।…]+""")
    private val uncertainPunctuation = Regex("""[?？…]|\.\s*\.""")

    fun words(raw: String) = VoiceVocabulary.normalize(raw).replace('’', '\'').replace(separators, " ").trim()

    fun repeat(raw: String) = words(raw) in setOf(
        "repeat", "say again", "repeat please", "again", "फिर से", "दोहराओ", "दोहराएँ", "फिर बोलो",
        "আবার", "আবার বলো", "আবার বলুন"
    )

    private val ordinals = listOf(
        setOf("1", "one", "first", "पहला", "पहली", "एक", "প্রথম", "প্রথমটা", "এক"),
        setOf("2", "two", "second", "दूसरा", "दूसरी", "दो", "দ্বিতীয়", "দ্বিতীয়টা", "দুই"),
        setOf("3", "three", "third", "तीसरा", "तीसरी", "तीन", "তৃতীয়", "তিন")
    ).map { it.mapTo(mutableSetOf(), VoiceVocabulary::normalize) }

    fun ordinal(raw: String): Int {
        val reply = words(raw).removePrefix("the ").removeSuffix(" one")
        return reply.toIntOrNull()?.takeIf { it > 0 }?.minus(1)
            ?: ordinals.indexOfFirst { reply in it }
    }

    private val hesitation = setOf("maybe", "unsure", "not sure", "शायद", "पता नहीं", "হয়তো", "জানি না")
        .mapTo(mutableSetOf(), VoiceVocabulary::normalize)

    fun uncertain(raw: String) = raw.isBlank() || words(raw) in hesitation ||
        (words(raw) in VoiceVocabulary.affirmative && parse(raw) != Answer.CONFIRMED)

    // A rejection can introduce an explicit replacement. Never pass its remainder to
    // the approval parser as a positive answer, even if it consists of just "yes".
    fun correction(raw: String): String {
        val text = words(raw)
        val revision = if (text.startsWith("no i meant ") ||
            (text.startsWith("no ") && text.endsWith(" instead"))) text.removePrefix("no ") else text
        return revision.removePrefix("i meant ").removePrefix("change to ").removePrefix("make it ")
            .removePrefix("instead ").removeSuffix(" instead")
    }

    fun parse(raw: String): Answer {
        val text = words(raw)
        return when {
            text.contains("never mind") || text.split(' ').any { it in VoiceVocabulary.negative } -> Answer.CANCELLED
            // Only an entire affirmative phrase authorizes the action.
            text in VoiceVocabulary.affirmative && !uncertainPunctuation.containsMatchIn(raw) -> Answer.CONFIRMED
            else -> Answer.AMBIGUOUS
        }
    }
}

/** Optional engine scores can reject a choice, never grant authorization. Android uses -1 for unknown. */
object RecognitionPolicy {
    @JvmStatic
    fun uncertain(options: List<String?>, scores: FloatArray?): Boolean {
        val top = options.firstOrNull()?.trim().orEmpty()
        if (top.isEmpty()) return true
        val score = scores?.firstOrNull()
        if (score != null && score != -1f && score !in 0.5f..1f) return true
        val answer = ConfirmationParser.parse(top)
        val correction = ConfirmationParser.correction(top)
        return options.drop(1).any { alternative ->
            val other = alternative?.trim().orEmpty()
            val rival = ConfirmationParser.parse(other)
            // Synonymous complete approvals agree. Two different names or actions do not,
            // even if both happen to be classified as ambiguous confirmation answers.
            other.isBlank() || rival != answer || when (answer) {
                ConfirmationParser.Answer.AMBIGUOUS -> ConfirmationParser.words(other) != ConfirmationParser.words(top)
                ConfirmationParser.Answer.CANCELLED -> {
                    // "No, I meant ..." can introduce a new recipient. Plain refusals agree.
                    val alternativeCorrection = ConfirmationParser.correction(other)
                    correction != alternativeCorrection &&
                        (ConfirmationParser.parse(correction) == ConfirmationParser.Answer.AMBIGUOUS ||
                            ConfirmationParser.parse(alternativeCorrection) == ConfirmationParser.Answer.AMBIGUOUS)
                }
                ConfirmationParser.Answer.CONFIRMED -> false
            }
        }
    }
}
