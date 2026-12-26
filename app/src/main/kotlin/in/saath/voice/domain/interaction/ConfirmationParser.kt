package `in`.saath.voice.domain.interaction

import `in`.saath.voice.domain.command.VoiceVocabulary

internal object ConfirmationParser {
    enum class Answer { CONFIRMED, CANCELLED, AMBIGUOUS }
    private val separators = Regex("""[\s.,!?।…]+""")

    fun parse(raw: String): Answer {
        val text = VoiceVocabulary.normalize(raw).replace('’', '\'').replace(separators, " ").trim()
        return when {
            text.contains("never mind") || text.split(' ').any { it in VoiceVocabulary.negative } -> Answer.CANCELLED
            // Only an entire affirmative phrase authorizes the action.
            text in VoiceVocabulary.affirmative -> Answer.CONFIRMED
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
        val score = scores?.firstOrNull()?.takeIf { it in 0f..1f }
        if (score != null && score < 0.5f) return true
        val answer = ConfirmationParser.parse(top)
        return options.withIndex().drop(1).any { (i, text) ->
            val other = text?.trim().orEmpty()
            if (other.isEmpty() || top.equals(other, true)) return@any false
            val rival = ConfirmationParser.parse(other)
            val conflicting = (answer == ConfirmationParser.Answer.CONFIRMED && rival != answer) ||
                (answer != ConfirmationParser.Answer.CANCELLED && rival == ConfirmationParser.Answer.CANCELLED)
            val rivalScore = scores?.getOrNull(i)?.takeIf { it in 0f..1f }
            conflicting || (score != null && rivalScore != null && score - rivalScore <= 0.1f && answer != rival)
        }
    }
}
