package voice.saath.domain.command

import `in`.saath.voice.contact.Contact
import `in`.saath.voice.contact.ContactRepository
import `in`.saath.voice.command.ContactResolver
import `in`.saath.voice.command.InterpretedCommand as OldInterpretedCommand
import `in`.saath.voice.command.ResolutionResult as OldResolutionResult
import `in`.saath.voice.command.CommandType as OldCommandType
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.speech.SpeechResultListener
import `in`.saath.voice.speech.SpeechRecognizer

public class CommandParser(
    private val contactRepository: ContactRepository,
    private val speechRecognizer: SpeechRecognizer?
) {
    private val resolver = ContactResolver()
    private val config: SpeechConfiguration = SpeechConfiguration.getInstance(null)
    private val stopWords: Set<String> = config.getStopWords()
    private val findKeywords: Set<String> = config.getFindKeywords()
    private val openChatKeywords: Set<String> = config.getOpenChatKeywords()
    private val callKeywords: Set<String> = config.getCallKeywords()
    private val voiceCallKeywords: Set<String> = config.getVoiceCallKeywords()
    private val videoCallKeywords: Set<String> = config.getVideoCallKeywords()
    private val cancelKeywords: Set<String> = config.getCancelKeywords()
    private val relationshipKeywords: Set<String> = config.getRelationshipKeywords()
    private val negationKeywords: Set<String> = config.getNegationKeywords()
    private fun newToAction(new: CommandType): OldCommandType = when (new) {
        CommandType.FIND -> OldCommandType.FIND
        CommandType.OPEN_CHAT -> OldCommandType.OPEN_CHAT
        CommandType.CALL -> OldCommandType.CALL
        CommandType.VOICE_CALL -> OldCommandType.VOICE_CALL
        CommandType.VIDEO_CALL -> OldCommandType.VIDEO_CALL
        CommandType.CANCEL -> OldCommandType.CANCEL
        CommandType.UNKNOWN -> OldCommandType.UNKNOWN
    }
    public fun parse(rawInput: String?): InterpretedCommand {
        if (rawInput == null || rawInput.trim().isEmpty()) {
            return InterpretedCommand(
                OldCommandType.UNKNOWN, null, null, false, null, rawInput!!, "unknown"
            )
        }
        val lower = rawInput.lowercase()
        val negated = containsAny(lower, negationKeywords)
        val isCancel = containsAny(lower, cancelKeywords)
        if (isCancel) {
            return InterpretedCommand(
                OldCommandType.CANCEL, null, null, true, null, rawInput!!, "unknown"
            )
        }
        val contactName = extractName(rawInput, lower)
        val relationship = extractRelationship(lower)
        val platform = extractPlatform(lower)
        val langHint = detectLanguageHint(lower)
        val action = detectAction(lower)
        if (newToAction(action) == OldCommandType.UNKNOWN) {
            return InterpretedCommand(
                OldCommandType.UNKNOWN, null, null, negated, platform, rawInput!!, langHint
            )
        }
        return InterpretedCommand(newToAction(action), contactName, relationship, negated, platform, rawInput!!, langHint)
    }
    public fun resolve(rawInput: String): OldResolutionResult {
        val cmd = parse(rawInput)
        val oldCmd = cmd as OldInterpretedCommand
        val oldRes = resolver.resolve(oldCmd, contactRepository) as OldResolutionResult
        val matches = java.util.ArrayList<Contact>()
        if (oldRes.getMatches() != null) {
            for (c in oldRes.getMatches()) {
                matches.add(c)
            }
        }
        return OldResolutionResult(
            matches,
            oldRes.getStatusMessage(),
            oldRes.needsUserSelection(),
            oldRes.needsTeach(),
            oldRes.needsClarification()
        )
    }
    public fun handleVoiceInput(rawInput: String, listener: SpeechResultListener) {
        val cmd = parse(rawInput)
        val action = newToAction(cmd.getActionValue())
        if (action == OldCommandType.UNKNOWN) {
            listener.onError("Unknown command: $rawInput")
            return
        }
        if (action == OldCommandType.CANCEL) {
            listener.onResult("Cancelled.")
            return
        }
        val oldCmd = cmd as OldInterpretedCommand
        val oldRes = resolver.resolve(oldCmd, contactRepository) as OldResolutionResult
        if (oldRes.needsClarification()) {
            listener.onError(oldRes.getStatusMessage())
            return
        }
        if (oldRes.needsTeach()) {
            listener.onError(oldRes.getStatusMessage() + " Teach another name?")
            return
        }
        if (oldRes.needsUserSelection()) {
            listener.onError(oldRes.getStatusMessage() + " Please select a contact.")
            return
        }
        val match = if (oldRes.getMatches().isEmpty()) null else oldRes.getMatches().get(0)
        if (match == null) {
            listener.onError("Could not resolve contact.")
            return
        }
        val msg = buildResultMessage(cmd, match)
        listener.onResult(msg)
    }
    private fun detectAction(lower: String): CommandType {
        if (containsAny(lower, videoCallKeywords)) return CommandType.VIDEO_CALL
        if (containsAny(lower, voiceCallKeywords)) return CommandType.VOICE_CALL
        if (containsAny(lower, callKeywords)) return CommandType.CALL
        if (containsAny(lower, findKeywords)) return CommandType.FIND
        if (containsAny(lower, openChatKeywords)) return CommandType.OPEN_CHAT
        return CommandType.UNKNOWN
    }
    private fun extractName(raw: String, lower: String): String? {
        val tokens = raw.split("\\s+".toRegex())
        for (t in tokens) {
            val clean = t.replace("[^a-zA-Z0-9\\u0900-\\u097F\\u0980-\\u09FF\\u09F0-\\u09F9]", "")
            if (clean.length <= 2) continue
            val lc = clean.lowercase()
            if (stopWords.contains(lc)) continue
            if (containsAny(lc, findKeywords)) continue
            if (containsAny(lc, openChatKeywords)) continue
            if (containsAny(lc, callKeywords)) continue
            if (containsAny(lc, voiceCallKeywords)) continue
            if (containsAny(lc, videoCallKeywords)) continue
            if (containsAny(lc, cancelKeywords)) continue
            if (containsAny(lc, relationshipKeywords)) continue
            if (lc == "whatsapp" || lc == "chat" || lc == "call" || lc == "find" || lc == "open") continue
            return clean
        }
        return null
    }
    private fun extractRelationship(lower: String): String? {
        val tokens = lower.split("\\s+".toRegex())
        for (t in tokens) {
            val clean = t.replace("[^a-zA-Z0-9\\u0900-\\u097F\\u0980-\\u09FF\\u09F0-\\u09F9]", "")
            val lc = clean.lowercase()
            if (stopWords.contains(lc) || clean.isEmpty()) continue
            if (containsAny(lc, relationshipKeywords)) {
                return clean
            }
        }
        return null
    }
    private fun extractPlatform(lower: String): String? {
        val platform = config.getDefaultPlatform()
        if (platform == null) return null
        if (lower.contains(platform)) return platform
        return null
    }
    private fun detectLanguageHint(lower: String): String {
        if (lower.matches("""^.*[\\u0900-\\u097F].*$""".toRegex())) return "hi"
        if (lower.matches("""^.*[\\u0980-\\u09FF].*$""".toRegex())) return "bn"
        if (lower.matches("""^.*[a-z].*$""".toRegex())) return "en"
        return "unknown"
    }
    private fun containsAny(text: String, keywords: Set<String>): Boolean {
        for (kw in keywords) {
            if (text.contains(kw)) return true
        }
        return false
    }
    private fun buildResultMessage(cmd: InterpretedCommand, match: Contact): String {
        val sb = java.lang.StringBuilder()
        sb.append("Action: ").append(cmd.getActionValue())
        val name = cmd.getContactNameValue()
        if (name != null && name.isNotEmpty()) {
            sb.append(", name: ").append(name)
        }
        val rel = cmd.getRelationshipValue()
        if (rel != null && rel.isNotEmpty()) {
            sb.append(", relationship: ").append(rel)
        }
        val platform = cmd.getPlatformValue()
        if (platform != null) {
            sb.append(", platform: ").append(platform)
        }
        sb.append(", resolved to: ").append(match.getExactName())
        return sb.toString()
    }
}
