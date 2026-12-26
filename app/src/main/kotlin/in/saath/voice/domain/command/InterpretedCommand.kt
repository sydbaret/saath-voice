package `in`.saath.voice.domain.command

data class InterpretedCommand(
    val action: CommandType,
    val contactName: String?,
    val relationship: String?,
    val isNegated: Boolean,
    val platform: String?,
    val rawInput: String,
    val languageHint: String
)
