package `in`.saath.voice.domain.interaction

import android.content.Context
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.MainThread
import `in`.saath.voice.R
import `in`.saath.voice.adapter.message
import `in`.saath.voice.audio.AudioPlaybackManager
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.domain.command.CommandParser
import `in`.saath.voice.domain.command.CommandType
import `in`.saath.voice.domain.command.InterpretedCommand
import `in`.saath.voice.domain.command.ResolutionResult
import `in`.saath.voice.permission.PermissionManager
import `in`.saath.voice.speech.SpeechFailure
import `in`.saath.voice.speech.SpeechRecognizer
import `in`.saath.voice.speech.SpeechResultListener
import `in`.saath.voice.speech.SpeechSynthesisProvider
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** One owner per voice panel. Provider callbacks are serialized on the main thread. */
@MainThread
class VoiceInteractionManager internal constructor(
    private val context: Context,
    private val speechRecognizer: SpeechRecognizer,
    private val commandParser: CommandParser,
    private val navigation: ContactNavigation,
    private val synthesisProvider: SpeechSynthesisProvider,
    private val config: SpeechConfiguration,
    private val audio: PromptAudio,
    clock: ElapsedClock,
    worker: CoroutineDispatcher
) {
    @JvmOverloads
    constructor(
        context: Context,
        speechRecognizer: SpeechRecognizer,
        commandParser: CommandParser,
        navigation: ContactNavigation,
        synthesisProvider: SpeechSynthesisProvider,
        config: SpeechConfiguration,
        playbackManager: AudioPlaybackManager,
        clock: ElapsedClock = ElapsedClock(SystemClock::elapsedRealtime),
        worker: CoroutineDispatcher = Dispatchers.Default
    ) : this(context, speechRecognizer, commandParser, navigation, synthesisProvider, config,
        AndroidPromptAudio(context, playbackManager), clock, worker)

    interface InteractionCallback {
        fun onListening()
        fun onUnderstanding(raw: String)
        fun onIdentifyingContact(contactName: String)
        fun onConfirmation(prompt: String)
        fun onPerformingAction()
        fun onSuccess(result: String)
        fun onFailure(error: String)
        fun onCancelled()
        fun onReplyListening() {}
        fun onTranscribing() {}
        fun onTapRequired(reason: String) {}
        fun onRecovery(reason: String, recovery: Recovery) = onFailure(reason)
    }

    private data class Request(val command: InterpretedCommand, val id: String, val name: String)
    private enum class State { IDLE, LISTENING, CLARIFYING, CONFIRMING, VERIFYING, NAVIGATING }

    private val turn = VoiceTurn(clock)
    private val scans = CoroutineScope(worker)
    private var scan: Job? = null
    private var strings = context
    private val main = Handler(Looper.getMainLooper())
    private var callback: InteractionCallback? = null
    private var state = State.IDLE
    private var pending: Request? = null
    private var incomplete: InterpretedCommand? = null
    private var retries = 0
    private var clarifications = 0
    private var cancelNavigation: Runnable? = null
    private var clarifyingCommand: InterpretedCommand? = null
    private var step = 0L
    private val timeout = Runnable { expire() }

    fun setCallback(callback: InteractionCallback) {
        this.callback = callback
    }

    fun start() {
        if (state != State.IDLE || callback == null) return
        strings = context.createConfigurationContext(Configuration(context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(config.languageCode))
        })
        if (!PermissionManager.hasRecordAudio(context)) {
            callback?.onFailure(strings.getString(R.string.str_microphone_required))
            return
        }
        turn.start()
        state = State.LISTENING
        speechRecognizer.stop()
        synthesisProvider.stop()
        speechRecognizer.setLanguage(config.languageCode)
        listen()
    }

    private fun expire() {
        if (state == State.IDLE) return
        val message = when (state) {
            State.CONFIRMING, State.VERIFYING -> R.string.str_confirmation_timeout
            else -> R.string.voice_no_response
        }
        fail(strings.getString(message))
    }

    private fun current(token: Long): Boolean {
        if (token != step || state == State.IDLE) return false
        if (turn.isLive()) return true
        expire()
        return false
    }

    private fun phase(duration: Long): Boolean {
        if (!current(step)) return false
        main.removeCallbacks(timeout)
        val remaining = turn.enterPhase(duration)
        if (remaining == 0L) {
            expire()
            return false
        }
        main.postDelayed(timeout, remaining)
        return true
    }

    private fun listen() {
        val token = ++step
        val reply = state != State.LISTENING
        val startMs = if (reply) config.confirmationTimeoutMs else config.maxDurationMs
        if (!phase(startMs.toLong())) return
        try {
            speechRecognizer.startListening(object : SpeechResultListener {
                private var ready = false
                private var capturing = false
                private var transcribing = false

                private fun showListening() {
                    if (!current(token) || ready || transcribing) return
                    ready = true
                    if (reply) callback?.onReplyListening() else callback?.onListening()
                }

                override fun onReadyForSpeech() {
                    if (Looper.myLooper() == main.looper) showListening() else main.post { showListening() }
                }

                override fun onSpeechStarted() {
                    main.post {
                        if (!current(token) || capturing || transcribing) return@post
                        capturing = true
                        if (phase(config.maxDurationMs.toLong())) showListening()
                    }
                }

                override fun onTranscribing() {
                    main.post {
                        if (!current(token) || transcribing) return@post
                        transcribing = true
                        if (phase(config.timeoutMs + 1_000L)) callback?.onTranscribing()
                    }
                }

                override fun onResult(result: String) {
                    main.post {
                        if (!current(token)) return@post
                        endSpeech()
                        when (state) {
                            State.LISTENING, State.CLARIFYING -> handleRequest(result.trim())
                            State.CONFIRMING -> handleAnswer(result)
                            else -> Unit
                        }
                    }
                }

                override fun onFailure(failure: SpeechFailure) {
                    main.post { if (current(token)) voiceFailed(strings.getString(failure.message)) }
                }

                override fun onError(error: String) {
                    main.post {
                        if (!current(token)) return@post
                        val message = if (speechRecognizer.isAvailable) R.string.speech_failed else R.string.voice_engine_missing
                        voiceFailed(strings.getString(message))
                    }
                }
            })
        } catch (_: RuntimeException) {
            if (current(token)) voiceFailed(strings.getString(R.string.speech_failed))
        }
    }

    private fun handleRequest(raw: String) {
        val token = step
        callback?.onUnderstanding(raw)
        if (!current(token)) return
        val response = commandParser.parse(raw)
        if (response.action == CommandType.CANCEL || response.isNegated) return cancel()
        val previous = incomplete
        // Carry a field only into an answer that supplies the other one. A full request replaces both.
        val command = when {
            response.conflictingRecipients -> response
            previous == null -> response
            previous.action != CommandType.UNKNOWN && response.action == CommandType.UNKNOWN ->
                commandParser.parse(previous.rawInput + " " + raw)
            previous.action == CommandType.UNKNOWN && response.action != CommandType.UNKNOWN &&
                response.contactName.isNullOrBlank() && response.relationship.isNullOrBlank() ->
                commandParser.parse(raw + " " + previous.rawInput)
            else -> response
        }
        if (command.isNegated || command.action == CommandType.CANCEL) return cancel()
        if (command.conflictingRecipients) {
            incomplete = null
            return clarify(strings.getString(R.string.safety_one_person))
        }
        if (command.action == CommandType.UNKNOWN) {
            val candidate = commandParser.recipient(raw)
            return lookup(candidate) { resolution ->
                incomplete = candidate.copy(action = CommandType.UNKNOWN).takeIf { resolution.matches.size == 1 }
                val fallback = if (incomplete == null) R.string.voice_repeat_request else R.string.safety_which_action
                askFor("action", fallback)
            }
        }
        if (command.contactName.isNullOrBlank() && command.relationship.isNullOrBlank()) {
            incomplete = command
            return askFor("recipient", R.string.voice_which_contact)
        }
        lookup(command) { resolution -> identify(command, resolution) }
    }

    private fun askFor(field: String, fallback: Int) {
        clarify(config.getClarificationTemplate(field, config.languageCode)
            ?.takeIf { it.isNotBlank() } ?: strings.getString(fallback))
    }

    // Room publishes a new immutable list on every edit. Discard a background result if its
    // source was replaced, even when the old list happened to contain a single matching name.
    private fun lookup(command: InterpretedCommand, complete: (ResolutionResult) -> Unit) {
        val token = step
        val snapshot = commandParser.snapshot()
        if (snapshot.size < BACKGROUND_THRESHOLD) {
            val result = commandParser.resolve(command, snapshot) {}
            if (current(token)) complete(result)
            return
        }
        // Verification remains cancellable while Saath is in the foreground. Acting starts only
        // once the second scan succeeds. CPU work never renews the original response deadline.
        if (state == State.VERIFYING) callback?.onUnderstanding(command.rawInput)
        if (!current(token)) return
        main.postDelayed(timeout, turn.remainingMs())
        scan = scans.launch {
            val result = commandParser.resolve(command, snapshot) { ensureActive() }
            ensureActive()
            main.post {
                if (!current(token)) return@post
                main.removeCallbacks(timeout)
                scan = null
                if (snapshot !== commandParser.snapshot()) fail(strings.getString(R.string.nav_changed))
                else complete(result)
            }
        }
    }

    private fun identify(command: InterpretedCommand, resolution: ResolutionResult) {
        val match = resolution.matches.singleOrNull()
        when {
            resolution.needsClarification() -> {
                incomplete = null
                return clarify(strings.getString(R.string.safety_one_person))
            }
            resolution.needsUserSelection() -> {
                clarifyingCommand = command
                return clarify(strings.getString(R.string.voice_multiple_contacts))
            }
            resolution.needsTeach() || match == null || match.exactName.isBlank() ->
                return fail(strings.getString(R.string.voice_contact_missing), Recovery.ADD_CONTACT)
        }
        val request = Request(command, match.id, match.exactName)
        incomplete = null
        pending = request
        state = State.CONFIRMING
        askConfirmation(request)
    }

    private fun clarify(question: String) {
        if (++clarifications > MAX_CLARIFICATIONS) return fail(strings.getString(R.string.msg_unknown_command))
        state = State.CLARIFYING
        prompt(question)
    }

    private fun askConfirmation(request: Request) {
        val question = when (request.command.action) {
            CommandType.OPEN_CHAT -> R.string.safety_chat
            CommandType.FIND -> R.string.safety_find
            CommandType.CALL, CommandType.VOICE_CALL -> R.string.safety_voice
            CommandType.VIDEO_CALL -> R.string.safety_video
            else -> return cancel()
        }
        val text = strings.getString(question, request.name)
        prompt(if (retries == 0) text else strings.getString(R.string.str_confirmation_retry) + " " + text)
    }

    fun repeatPrompt() {
        val request = pending ?: return
        if (state != State.CONFIRMING || !current(step)) return
        endSpeech()
        askConfirmation(request)
    }

    private fun prompt(text: String) {
        val token = ++step
        if (!phase(config.timeoutMs + 1_000L)) return
        turn.beginPrompt(state == State.CONFIRMING)
        if (state == State.CONFIRMING) callback?.onConfirmation(text) else callback?.onIdentifyingContact(text)
        if (!current(token)) return
        try {
            if (!synthesisProvider.isAvailable) return voiceFailed(strings.getString(SpeechFailure.PLAYBACK.message))
            synthesisProvider.synthesize(text, object : SpeechResultListener {
                override fun onResult(result: String) {
                    main.post { if (current(token)) playPrompt(result) else audio.discard(result) }
                }
                override fun onFailure(failure: SpeechFailure) {
                    main.post { if (current(token)) voiceFailed(strings.getString(failure.message)) }
                }
                override fun onError(error: String) = onFailure(SpeechFailure.PLAYBACK)
            })
        } catch (_: RuntimeException) {
            if (current(token)) voiceFailed(strings.getString(SpeechFailure.PLAYBACK.message))
        }
    }

    private fun playPrompt(path: String) {
        val token = ++step
        if (!phase(config.timeoutMs.toLong())) return audio.discard(path)
        try {
            if (!synthesisProvider.isAvailable) {
                audio.discard(path)
                return voiceFailed(strings.getString(SpeechFailure.DISCONNECTED.message))
            }
            audio.play(path) { completed ->
                main.post {
                    if (!current(token)) return@post
                    if (!completed) return@post voiceFailed(strings.getString(SpeechFailure.PLAYBACK.message))
                    if (!synthesisProvider.isAvailable) {
                        return@post voiceFailed(strings.getString(SpeechFailure.DISCONNECTED.message))
                    }
                    turn.playbackCompleted()
                    listen()
                }
            }
        } catch (_: RuntimeException) {
            audio.discard(path)
            if (current(token)) voiceFailed(strings.getString(SpeechFailure.PLAYBACK.message))
        }
    }

    /** Keep the displayed request available to touch, never turn an audio error into permission to listen. */
    private fun voiceFailed(reason: String) {
        if (state != State.CONFIRMING) return fail(reason)
        endSpeech()
        turn.tapOnly()
        if (phase(config.confirmationTimeoutMs.toLong())) callback?.onTapRequired(reason)
    }

    private fun handleAnswer(raw: String) {
        when (ConfirmationParser.parse(raw)) {
            ConfirmationParser.Answer.CONFIRMED -> approve(spoken = true)
            ConfirmationParser.Answer.CANCELLED -> cancel()
            ConfirmationParser.Answer.AMBIGUOUS -> {
                if ("saaras" == speechRecognizer.providerName) {
                    return voiceFailed(strings.getString(SpeechFailure.UNCERTAIN.message))
                }
                if (++retries > config.maxConfirmationRetries) return fail(strings.getString(R.string.voice_no_response))
                pending?.let(::askConfirmation)
            }
        }
    }

    fun confirm() = approve(spoken = false)

    private fun approve(spoken: Boolean) {
        val request = pending ?: return
        if (state != State.CONFIRMING || !current(step) || !turn.allowApproval(spoken)) return
        endSpeech()
        state = State.VERIFYING
        lookup(request.command) { resolution -> launchVerified(request, resolution) }
    }

    private fun launchVerified(request: Request, resolution: ResolutionResult) {
        val contact = resolution.matches.singleOrNull()
        if (resolution.needsClarification() || resolution.needsTeach() || resolution.needsUserSelection() ||
            contact == null || contact.id != request.id || contact.exactName != request.name) {
            return fail(strings.getString(R.string.nav_changed))
        }
        if (!current(step)) return
        state = State.NAVIGATING
        val token = step
        callback?.onPerformingAction()
        if (!current(token) || !phase(config.whatsAppTimeoutMs + 1_000L)) return
        cancelNavigation = navigation.navigate(request.command.action, request.name) { result ->
            main.post {
                if (!current(token)) return@post
                cancelNavigation = null
                val message = strings.getString(result.message)
                reset()
                if (result.success) callback?.onSuccess(message) else callback?.onFailure(message)
            }
        }
    }

    fun stop() = cancel()

    fun cancel() {
        if (state == State.IDLE) return
        reset()
        callback?.onCancelled()
    }

    fun selectContact(contactId: String) {
        if (state != State.CLARIFYING) return
        val command = clarifyingCommand ?: return
        val snapshot = commandParser.snapshot()
        val contact = snapshot.find { it.id == contactId }
            ?: return fail(strings.getString(R.string.voice_contact_missing), Recovery.ADD_CONTACT)
        val request = Request(command, contact.id, contact.exactName)
        incomplete = null
        pending = request
        state = State.CONFIRMING
        askConfirmation(request)
    }

    fun cancelSelection() = cancel()

    fun release() {
        callback = null
        reset()
        scans.cancel()
    }

    private fun fail(reason: String, recovery: Recovery = Recovery.RETRY) {
        reset()
        callback?.onRecovery(reason, recovery)
    }

    private fun endSpeech() {
        // Invalidate queued recognition, synthesis and playback replies before stopping providers.
        step++
        main.removeCallbacks(timeout)
        speechRecognizer.stop()
        synthesisProvider.stop()
        audio.stop()
    }

    private fun reset() {
        state = State.IDLE
        turn.cancel()
        scan?.cancel()
        scan = null
        incomplete = null
        pending = null
        clarifyingCommand = null
        retries = 0
        clarifications = 0
        endSpeech()
        audio.release()
        cancelNavigation?.run()
        cancelNavigation = null
    }

    private companion object {
        const val MAX_CLARIFICATIONS = 2
        const val BACKGROUND_THRESHOLD = 32
    }
}
