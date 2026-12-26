package voice.saath.domain.command
import `in`.saath.voice.contact.Contact
import `in`.saath.voice.command.CommandType as OldCommandType
import `in`.saath.voice.command.InterpretedCommand as OldInterpretedCommand
public class InterpretedCommand(
    private val _action: OldCommandType,
    private val _contactName: String?,
    private val _relationship: String?,
    private val _isNegated: Boolean,
    private val _platform: String?,
    private val _rawInput: String,
    private val _languageHint: String
) : OldInterpretedCommand(
    _action,
    _contactName,
    _relationship,
    _isNegated,
    _platform,
    _rawInput,
    _languageHint
) {
    public fun getActionValue(): CommandType = when (_action) {
        OldCommandType.FIND -> CommandType.FIND
        OldCommandType.OPEN_CHAT -> CommandType.OPEN_CHAT
        OldCommandType.CALL -> CommandType.CALL
        OldCommandType.VOICE_CALL -> CommandType.VOICE_CALL
        OldCommandType.VIDEO_CALL -> CommandType.VIDEO_CALL
        OldCommandType.CANCEL -> CommandType.CANCEL
        OldCommandType.UNKNOWN -> CommandType.UNKNOWN
    }
    public fun getContactNameValue(): String? = _contactName
    public fun getRelationshipValue(): String? = _relationship
    public fun isNegatedValue(): Boolean = _isNegated
    public fun getPlatformValue(): String? = _platform
    public fun getRawInputValue(): String = _rawInput
    public fun getLanguageHintValue(): String = _languageHint
    override fun toString(): String {
        return "InterpretedCommand{action=$_action, contactName=$_contactName, relationship=$_relationship, negated=$_isNegated, platform=$_platform, rawInput=$_rawInput, lang=$_languageHint}"
    }
}
