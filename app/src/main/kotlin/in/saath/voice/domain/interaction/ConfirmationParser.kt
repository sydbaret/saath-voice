package `in`.saath.voice.domain.interaction

internal object ConfirmationParser {
    enum class Answer { CONFIRMED, CANCELLED, AMBIGUOUS }

    private val affirmative = setOf(
        "हाँ", "हां", "जी", "ठीक है", "हाँ ठीक है", "हाँ जी", "हां जी", "haan",
        "হ্যাঁ", "ঠিক", "হ্যাঁ ঠিক", "হ্যাঁ হ্যাঁ",
        "yes", "yeah", "yep", "sure", "okay", "ok"
    )
    private val negative = setOf(
        "रुक", "रुकिए", "रुको", "रद्द", "बंद", "नहीं", "नही", "मत", "ना", "nahi",
        "থামুন", "থাম", "থামো", "বন্ধ", "বাতিল", "না",
        "stop", "cancel", "quit", "no", "nope", "not", "don't", "dont"
    )
    private val separators = Regex("""[\s.,!?।…]+""")

    fun parse(raw: String): Answer {
        val text = raw.lowercase().replace('’', '\'').replace(separators, " ").trim()
        return when {
            text.contains("never mind") || text.split(' ').any { it in negative } -> Answer.CANCELLED
            // Only an entire affirmative phrase authorizes the action. "Yesterday" and "yes, but wait" cannot.
            text in affirmative -> Answer.CONFIRMED
            else -> Answer.AMBIGUOUS
        }
    }
}
