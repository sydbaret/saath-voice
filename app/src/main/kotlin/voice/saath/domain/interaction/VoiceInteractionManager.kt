package voice.saath.domain.interaction

import android.content.Context
import android.os.Handler
import android.os.Looper
import `in`.saath.voice.R
import `in`.saath.voice.audio.AudioPlaybackManager
import `in`.saath.voice.command.CommandType as OldCommandType
import `in`.saath.voice.command.InterpretedCommand as OldInterpretedCommand
import `in`.saath.voice.command.ResolutionResult
import `in`.saath.voice.contact.Contact
import `in`.saath.voice.contact.ContactRepository
import `in`.saath.voice.permission.PermissionManager
import `in`.saath.voice.speech.SpeechResultListener
import `in`.saath.voice.speech.SpeechRecognizer
import `in`.saath.voice.speech.SpeechSynthesisProvider
import voice.saath.accessibility.WhatsAppNavigator
import voice.saath.accessibility.WhatsAppNavigationFSM
import `in`.saath.voice.conversation.ConfirmationParser
import `in`.saath.voice.conversation.ConfirmationResult
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.diagnostics.DevelopmentDiagnostics
import voice.saath.domain.command.CommandParser
import voice.saath.domain.command.CommandType
import voice.saath.domain.command.InterpretedCommand

public class VoiceInteractionManager private constructor(
    private val context: Context,
    private val speechRecognizer: SpeechRecognizer?,
    private val commandParser: CommandParser,
    private val contactRepository: ContactRepository,
    private val navigator: WhatsAppNavigator,
    private val synthesisProvider: SpeechSynthesisProvider
) {
    enum class ConversationState {
        IDLE, LISTENING_FOR_REQUEST, CONFIRMING, NAVIGATING, COMPLETED, CANCELLED, ERROR, CLARIFYING
    }

    public interface InteractionCallback {
        fun onListening()
        fun onUnderstanding(raw: String)
        fun onIdentifyingContact(contactName: String)
        fun onPerformingAction()
        fun onSuccess(result: String)
        fun onFailure(error: String)
        fun onCancelled()
    }

    private var active = false
    private var playbackManager: AudioPlaybackManager? = null
    private var playbackListener: AudioPlaybackManager.PlaybackStateListener? = null
    private var callback: InteractionCallback? = null
    private var navigationFSM: WhatsAppNavigationFSM? = null
    private val handler = Handler(Looper.getMainLooper())
    private var timeoutTask: Runnable? = null
    private var confirmationTimeoutTask: Runnable? = null
    private var confirmationListener: SpeechResultListener? = null
    private val config: SpeechConfiguration = SpeechConfiguration.getInstance(context)

    public companion object {
        @Volatile
        private var instance: VoiceInteractionManager? = null

        public fun resetInstance() {
            synchronized(VoiceInteractionManager::class.java) {
                instance = null
            }
        }

        public fun getInstance(
            context: Context,
            speechRecognizer: SpeechRecognizer?,
            commandParser: CommandParser,
            contactRepository: ContactRepository,
            navigator: WhatsAppNavigator,
            synthesisProvider: SpeechSynthesisProvider
        ): VoiceInteractionManager {
            if (instance == null) {
                synchronized(VoiceInteractionManager::class.java) {
                    if (instance == null) {
                        instance = VoiceInteractionManager(
                            context, speechRecognizer, commandParser,
                            contactRepository, navigator, synthesisProvider
                        )
                    }
                }
            }
            return instance!!
        }
    }

    public fun setCallback(callback: InteractionCallback) {
        this.callback = callback
    }

    public fun setSynthesisProvider(synthesisProvider: SpeechSynthesisProvider) {
        // Note: in current singleton pattern this is a no-op; callers should provide it at getInstance time.
    }

    public fun setPlaybackStateListener(listener: AudioPlaybackManager.PlaybackStateListener) {
        this.playbackListener = listener
        playbackManager?.setListener(listener)
    }

    private fun speak(text: String?) {
        if (synthesisProvider == null || text == null || text.isEmpty()) return
        if (playbackListener != null && playbackManager != null) {
            synthesisProvider.synthesize(text, object : SpeechResultListener {
                override fun onResult(result: String) {
                    playbackManager?.play(result)
                    speechRecognizer?.stop()
                }
                override fun onError(error: String) {}
            })
            synthesisProvider.synthesize(text, object : SpeechResultListener {
                override fun onResult(result: String) {}
                override fun onError(error: String) {}
            })
            return
        }
        synthesisProvider.synthesize(text, object : SpeechResultListener {
            override fun onResult(result: String) {}
            override fun onError(error: String) {}
        })
    }

    private fun generateConfirmation(cmd: InterpretedCommand, match: Contact?): String {
        val name = if (match != null) match.getSpokenName() else ""
        val resId = when (cmd.getActionValue()) {
            CommandType.OPEN_CHAT -> R.string.str_confirmation_open_chat
            CommandType.FIND -> R.string.str_confirmation_find
            else -> R.string.str_confirmation_default
        }
        return context.getString(resId, name)
    }

    private fun generateClarificationQuestion(cmd: InterpretedCommand): String {
        val field = determineMissingField(cmd)
        if (field == null) {
            return "I need a bit more information. Please try again."
        }
        val lang = cmd.getLanguageHint() ?: "en"
        val template = config.getClarificationTemplate(field, lang)
        return if (template.isNullOrEmpty()) {
            "Please provide $field."
        } else {
            template
        }
    }

    private fun determineMissingField(cmd: InterpretedCommand): String? {
        val action = cmd.getActionValue()
        if (action == CommandType.UNKNOWN ||
            action == CommandType.CANCEL
        ) {
            return null
        }
        if (action == CommandType.FIND ||
            action == CommandType.OPEN_CHAT
        ) {
            if (cmd.getContactNameValue().isNullOrEmpty()) {
                return "recipient"
            }
        } else if (action == CommandType.CALL) {
            if (cmd.getContactNameValue().isNullOrEmpty()) {
                return "recipient"
            }
        } else if (action == CommandType.VOICE_CALL ||
            action == CommandType.VIDEO_CALL
        ) {
            if (cmd.getContactNameValue().isNullOrEmpty()) {
                return "recipient"
            }
        }
        if (cmd.getContactNameValue() != null && !cmd.getContactNameValue()!!.isEmpty() &&
            cmd.getRelationshipValue() == null
        ) {
            return "relationship"
        }
        return null
    }

    private fun toOld(c: CommandType): OldCommandType = when (c) {
        CommandType.FIND -> OldCommandType.FIND
        CommandType.OPEN_CHAT -> OldCommandType.OPEN_CHAT
        CommandType.CALL -> OldCommandType.CALL
        CommandType.VOICE_CALL -> OldCommandType.VOICE_CALL
        CommandType.VIDEO_CALL -> OldCommandType.VIDEO_CALL
        CommandType.CANCEL -> OldCommandType.CANCEL
        CommandType.UNKNOWN -> OldCommandType.UNKNOWN
    }

    private fun mergeCommand(base: InterpretedCommand, update: InterpretedCommand): InterpretedCommand {
        val name = if (update.getContactNameValue() != null && !update.getContactNameValue()!!.isEmpty()) update.getContactNameValue() else base.getContactNameValue()
        val rel = if (update.getRelationshipValue() != null && !update.getRelationshipValue()!!.isEmpty()) update.getRelationshipValue() else base.getRelationshipValue()
        val platform = update.getPlatformValue() ?: base.getPlatformValue()
        val negated = update.isNegatedValue() || base.isNegatedValue()
        return InterpretedCommand(
            toOld(base.getActionValue()), name, rel, negated, platform, update.getRawInputValue(), update.getLanguageHintValue()
        )
    }

    public fun start() {
        val stopTime = System.currentTimeMillis()
        synchronized(this) {
            if (!active) {
                callback?.onFailure("Another voice interaction is already active.")
                return
            }
            active = true
        }
        if (!PermissionManager.hasRecordAudio(context)) {
            callback?.onFailure("Microphone permission required.")
            synchronized(this) { active = false }
            return
        }
        interactionStart = System.currentTimeMillis()
        state = ConversationState.IDLE
        DevelopmentDiagnostics.logStateTransition("IDLE", "LISTENING_FOR_REQUEST", interactionStart)
        callback?.onListening()
        if (playbackListener != null && playbackManager != null) {
            playbackManager?.setListener(playbackListener)
        }
        confirmationRetries = 0
        confirmationTimeoutTask = null
        if (speechRecognizer != null) {
            confirmationListener = object : SpeechResultListener {
                override fun onResult(raw: String) {
                    callback?.onUnderstanding(raw)
                    when (state) {
                        ConversationState.LISTENING_FOR_REQUEST -> handleInitialInput(raw)
                        ConversationState.CLARIFYING -> handleClarificationInput(raw)
                        ConversationState.CONFIRMING -> {
                            val conf = ConfirmationParser.parse(raw, pendingCommand?.getLanguageHintValue())
                            if (conf.getOutcome() == ConfirmationResult.Outcome.CONFIRMED) {
                                callback?.onPerformingAction()
                                navigationFSM = WhatsAppNavigationFSM(navigator, pendingContact, handler, context)
                                navigationFSM!!.start()
                                state = ConversationState.NAVIGATING
                                DevelopmentDiagnostics.logStateTransition("CONFIRMING", "NAVIGATING", System.currentTimeMillis())
                                speechRecognizer?.stop()
                                timeoutTask = object : Runnable {
                                    override fun run() {
                                        navigationFSM?.let { fsm ->
                                            if (fsm.getState() == WhatsAppNavigationFSM.NavigationState.COMPLETED) {
                                                callback?.onSuccess(fsm.getFeedback())
                                                speak(fsm.getFeedback())
                                            } else if (
                                                fsm.getState() == WhatsAppNavigationFSM.NavigationState.CANCELLED ||
                                                fsm.getState() == WhatsAppNavigationFSM.NavigationState.MANUAL_SELECTION
                                            ) {
                                                callback?.onFailure(fsm.getFeedback())
                                                speak(fsm.getFeedback())
                                            }
                                            cleanup()
                                        }
                                    }
                                }
                                handler.postDelayed(timeoutTask!!, config.getWhatsAppTimeoutMs().toLong())
                            } else if (
                                conf.getOutcome() == ConfirmationResult.Outcome.DENIED ||
                                conf.getOutcome() == ConfirmationResult.Outcome.CANCELLED
                            ) {
                                speak(context.getString(R.string.str_confirmation_denied)!!)
                                state = ConversationState.CANCELLED
                                cleanup()
                                callback?.onCancelled()
                            } else {
                                confirmationRetries++
                                if (confirmationRetries < 2) {
                                    speak(context.getString(R.string.str_confirmation_retry)!!)
                                    handler.removeCallbacks(confirmationTimeoutTask!!)
                                    confirmationTimeoutTask = object : Runnable {
                                        override fun run() {
                                            if (state == ConversationState.CONFIRMING) {
                                                callback?.onFailure(context.getString(R.string.str_confirmation_timeout)!!)
                                                state = ConversationState.ERROR
                                                cleanup()
                                            }
                                        }
                                    }
                                    handler.postDelayed(confirmationTimeoutTask!!, config.getConfirmationTimeoutMs().toLong())
                                } else {
                                    speak("क्षमा करें, जवाब स्पष्ट नहीं था।")
                                    state = ConversationState.ERROR
                                    cleanup()
                                    callback?.onFailure("Confirmation unclear after multiple attempts.")
                                }
                            }
                        }
                        else -> {
                        }
                    }
                }
                override fun onError(error: String) {
                    if (state == ConversationState.LISTENING_FOR_REQUEST ||
                        state == ConversationState.CONFIRMING ||
                        state == ConversationState.NAVIGATING ||
                        state == ConversationState.CLARIFYING
                    ) {
                        callback?.onFailure(error)
                        state = ConversationState.ERROR
                        cleanup()
                    }
                }
            }
            speechRecognizer.startListening(confirmationListener!!)
        }
    }

    private fun handleInitialInput(raw: String) {
        val cmd = commandParser.parse(raw)
        if (cmd.getActionValue() == CommandType.CANCEL) {
            callback?.onCancelled()
            synchronized(this) { active = false }
            cleanup()
            return
        }
        val res = commandParser.resolve(raw)
        if (res.needsClarification()) {
            currentInterpretedCommand = cmd
            conversationMemory.clear()
            speak(generateClarificationQuestion(cmd))
            state = ConversationState.CLARIFYING
            DevelopmentDiagnostics.logStateTransition("LISTENING_FOR_REQUEST", "CLARIFYING", System.currentTimeMillis())
            return
        }
        if (res.needsTeach() || res.needsUserSelection()) {
            callback?.onFailure(res.getStatusMessage())
            synchronized(this) { active = false }
            return
        }
        val matches = res.getMatches()
        val match = if (matches.isEmpty()) null else matches[0]
        pendingCommand = cmd
        pendingContact = match
        pendingConfirmationText = generateConfirmation(cmd, match)
        state = ConversationState.CONFIRMING
        DevelopmentDiagnostics.logStateTransition("LISTENING_FOR_REQUEST", "CONFIRMING", System.currentTimeMillis())
        askConfirmation(pendingConfirmationText!!)
        confirmationTimeoutTask = object : Runnable {
            override fun run() {
                if (state == ConversationState.CONFIRMING) {
                    callback?.onFailure(context.getString(R.string.str_confirmation_timeout)!!)
                    state = ConversationState.ERROR
                    cleanup()
                }
            }
        }
        handler.postDelayed(confirmationTimeoutTask!!, config.getConfirmationTimeoutMs().toLong())
    }

    private fun handleClarificationInput(raw: String) {
        val newCmd = commandParser.parse(raw)
        if (newCmd.getActionValue() == CommandType.CANCEL) {
            callback?.onCancelled()
            synchronized(this) { active = false }
            cleanup()
            return
        }
        if (newCmd.getContactNameValue() != null && !newCmd.getContactNameValue()!!.isEmpty()) {
            conversationMemory["recipient"] = newCmd.getContactNameValue()!!
        }
        if (newCmd.getRelationshipValue() != null && !newCmd.getRelationshipValue()!!.isEmpty()) {
            conversationMemory["relationship"] = newCmd.getRelationshipValue()!!
        }
        if (newCmd.getActionValue() != currentInterpretedCommand?.getActionValue()) {
            currentInterpretedCommand = newCmd
            conversationMemory.clear()
        } else {
            currentInterpretedCommand = mergeCommand(currentInterpretedCommand!!, newCmd)
        }
        val res = commandParser.resolve(raw)
        if (res.needsClarification()) {
            speak(generateClarificationQuestion(currentInterpretedCommand!!))
            return
        }
        if (res.needsTeach() || res.needsUserSelection()) {
            callback?.onFailure(res.getStatusMessage())
            synchronized(this) { active = false }
            return
        }
        val matches = res.getMatches()
        val match = if (matches.isEmpty()) null else matches[0]
        pendingCommand = currentInterpretedCommand
        pendingContact = match
        pendingConfirmationText = generateConfirmation(currentInterpretedCommand!!, match)
        state = ConversationState.CONFIRMING
        DevelopmentDiagnostics.logStateTransition("CLARIFYING", "CONFIRMING", System.currentTimeMillis())
        askConfirmation(pendingConfirmationText!!)
        confirmationTimeoutTask = object : Runnable {
            override fun run() {
                if (state == ConversationState.CONFIRMING) {
                    callback?.onFailure(context.getString(R.string.str_confirmation_timeout)!!)
                    state = ConversationState.ERROR
                    cleanup()
                }
            }
        }
        handler.postDelayed(confirmationTimeoutTask!!, config.getConfirmationTimeoutMs().toLong())
    }

    public fun stop() {
        val stopTime = System.currentTimeMillis()
        synchronized(this) {
            if (!active) return
            active = false
        }
        timeoutTask?.let { handler.removeCallbacks(it) }
        timeoutTask = null
        confirmationTimeoutTask?.let { handler.removeCallbacks(it) }
        confirmationTimeoutTask = null
        navigationFSM?.cancel()
        callback?.onCancelled()
        playbackManager?.stop()
        playbackManager?.release()
        synthesisProvider?.stop()
        speechRecognizer?.stop()
        cleanup()
        state = ConversationState.CANCELLED
        val duration = stopTime - interactionStart
        DevelopmentDiagnostics.logE2E("VoiceInteraction", duration, true)
    }

    private fun cleanup() {
        navigationFSM = null
        synthesisProvider?.stop()
        speechRecognizer?.stop()
    }

    private fun askConfirmation(text: String) {
        if (synthesisProvider == null || text.isNullOrEmpty()) return
        if (playbackListener != null && playbackManager != null) {
            synthesisProvider.synthesize(text, object : SpeechResultListener {
                override fun onResult(result: String) {
                    playbackManager?.play(result)
                    speechRecognizer?.stop()
                }
                override fun onError(error: String) {}
            })
            synthesisProvider.synthesize(text, object : SpeechResultListener {
                override fun onResult(result: String) {}
                override fun onError(error: String) {}
            })
            return
        }
        synthesisProvider.synthesize(text, object : SpeechResultListener {
            override fun onResult(result: String) {}
            override fun onError(error: String) {}
        })
    }

    private var interactionStart: Long = 0
    private var state: ConversationState = ConversationState.IDLE
    private var pendingCommand: InterpretedCommand? = null
    private var pendingContact: Contact? = null
    private var pendingConfirmationText: String? = null
    private var confirmationRetries = 0
    private var currentInterpretedCommand: InterpretedCommand? = null
    private val conversationMemory = mutableMapOf<String, String>()
    private val MAX_CONFIRMATION_RETRIES = 2
}
