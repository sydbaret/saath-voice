package `in`.saath.voice.domain.interaction

import android.content.Context
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import androidx.annotation.MainThread
import `in`.saath.voice.R
import `in`.saath.voice.audio.AudioPlaybackManager
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.domain.command.CommandParser
import `in`.saath.voice.domain.command.CommandType
import `in`.saath.voice.permission.PermissionManager
import `in`.saath.voice.speech.SpeechRecognizer
import `in`.saath.voice.speech.SpeechResultListener
import `in`.saath.voice.speech.SpeechSynthesisProvider
import java.io.File
import java.util.Locale

/** One owner per voice panel. Provider callbacks are serialized on the main thread. */
@MainThread
class VoiceInteractionManager(
    private val context: Context,
    private val speechRecognizer: SpeechRecognizer,
    private val commandParser: CommandParser,
    private val navigation: ContactNavigation,
    private val synthesisProvider: SpeechSynthesisProvider,
    private val config: SpeechConfiguration,
    private val playbackManager: AudioPlaybackManager
) {
    interface InteractionCallback {
        fun onListening()
        fun onUnderstanding(raw: String)
        fun onIdentifyingContact(contactName: String)
        fun onConfirmation(prompt: String)
        fun onPerformingAction()
        fun onSuccess(result: String)
        fun onFailure(error: String)
        fun onCancelled()
    }

    private data class Request(
        val transcript: String,
        val action: CommandType,
        val id: String,
        val name: String
    )

    private enum class State { IDLE, LISTENING, CLARIFYING, CONFIRMING, NAVIGATING }

    private var strings = context
    private val main = Handler(Looper.getMainLooper())
    private var callback: InteractionCallback? = null
    private var state = State.IDLE
    private var pending: Request? = null
    private var incomplete: String? = null
    private var retries = 0
    private var cancelNavigation: Runnable? = null
    private var step = 0L
    private val timeout = Runnable {
        val message = if (state == State.CONFIRMING) R.string.str_confirmation_timeout else R.string.voice_no_response
        fail(strings.getString(message))
    }

    fun setCallback(callback: InteractionCallback) {
        this.callback = callback
    }

    fun start() {
        if (state != State.IDLE || callback == null) return
        val locale = Locale.forLanguageTag(config.languageCode)
        strings = context.createConfigurationContext(Configuration(context.resources.configuration).apply {
            setLocale(locale)
        })
        if (!PermissionManager.hasRecordAudio(context)) {
            callback?.onFailure(strings.getString(R.string.str_microphone_required))
            return
        }
        speechRecognizer.stop()
        synthesisProvider.stop()
        speechRecognizer.setLanguage(config.languageCode)
        state = State.LISTENING
        callback?.onListening()
        listen()
    }

    private fun listen() {
        val token = ++step
        main.removeCallbacks(timeout)
        val duration = if (state == State.LISTENING) {
            config.maxDurationMs + config.timeoutMs.toLong()
        } else config.confirmationTimeoutMs.toLong()
        main.postDelayed(timeout, duration)
        try {
            speechRecognizer.startListening(object : SpeechResultListener {
                override fun onResult(result: String) {
                    main.post {
                        if (token != step) return@post
                        endSpeech()
                        when (state) {
                            State.LISTENING, State.CLARIFYING -> handleRequest(result.trim())
                            State.CONFIRMING -> handleAnswer(result)
                            else -> Unit
                        }
                    }
                }

                override fun onError(error: String) {
                    main.post {
                        if (token != step) return@post
                        // The confirmation buttons remain usable until the response deadline.
                        if (state == State.CONFIRMING) {
                            step++
                            speechRecognizer.stop()
                        } else {
                            val message = if (speechRecognizer.isAvailable) R.string.speech_failed else R.string.voice_engine_missing
                            fail(strings.getString(message))
                        }
                    }
                }
            })
        } catch (_: RuntimeException) {
            if (state != State.CONFIRMING) fail(strings.getString(R.string.voice_no_response))
        }
    }

    private fun handleRequest(raw: String) {
        callback?.onUnderstanding(raw)
        val response = commandParser.parse(raw)
        if (response.action == CommandType.CANCEL || response.isNegated) return cancel()

        // A standalone name can complete a prior verb. A new command replaces it entirely.
        val previous = incomplete
        val transcript = if (previous != null && response.action == CommandType.UNKNOWN) "$previous $raw" else raw
        val command = if (transcript == raw) response else commandParser.parse(transcript)
        if (command.action == CommandType.CANCEL || command.isNegated) return cancel()
        if (command.action == CommandType.UNKNOWN ||
            (command.contactName.isNullOrBlank() && command.relationship.isNullOrBlank())) {
            if (state == State.CLARIFYING) return fail(strings.getString(R.string.msg_unknown_command))
            val missingName = command.action != CommandType.UNKNOWN
            incomplete = transcript.takeIf { missingName }
            state = State.CLARIFYING
            val field = if (missingName) "recipient" else "action"
            val fallback = if (missingName) R.string.voice_which_contact else R.string.voice_repeat_request
            val question = config.getClarificationTemplate(field, config.languageCode)
                ?.takeIf { it.isNotBlank() } ?: strings.getString(fallback)
            callback?.onIdentifyingContact(question)
            prompt(question)
            return
        }

        val resolution = commandParser.resolve(transcript)
        val match = resolution.matches.singleOrNull()
        if (resolution.needsClarification() || resolution.needsTeach() || resolution.needsUserSelection() ||
            match == null || match.exactName.isBlank()) {
            val message = when {
                resolution.needsUserSelection() -> R.string.voice_multiple_contacts
                resolution.needsClarification() -> R.string.msg_unknown_command
                else -> R.string.voice_contact_missing
            }
            return fail(strings.getString(message))
        }
        val request = Request(transcript, command.action, match.id, match.exactName)
        pending = request
        state = State.CONFIRMING
        askConfirmation(request)
    }

    private fun askConfirmation(request: Request) {
        val question = when (request.action) {
            CommandType.OPEN_CHAT -> R.string.str_confirmation_open_chat
            CommandType.FIND -> R.string.str_confirmation_find
            CommandType.CALL, CommandType.VOICE_CALL -> R.string.voice_confirm_call
            CommandType.VIDEO_CALL -> R.string.voice_confirm_video
            else -> return cancel()
        }
        val text = strings.getString(question, request.name)
        val questionText = if (retries == 0) text
            else strings.getString(R.string.str_confirmation_retry) + " " + text
        callback?.onConfirmation(questionText)
        prompt(questionText)
    }

    private fun prompt(text: String) {
        if (!synthesisProvider.isAvailable) return listen()
        val token = ++step
        main.postDelayed(timeout, config.timeoutMs.toLong())
        try {
            synthesisProvider.synthesize(text, object : SpeechResultListener {
                override fun onResult(result: String) {
                    main.post {
                        if (token == step) playPrompt(result)
                        else File(result).takeIf { it.parentFile == context.cacheDir }?.delete()
                    }
                }
                override fun onError(error: String) {
                    main.post { if (token == step) listen() }
                }
            })
        } catch (_: RuntimeException) {
            listen()
        }
    }

    private fun playPrompt(path: String) {
        val token = ++step
        playbackManager.setListener(object : AudioPlaybackManager.PlaybackStateListener {
            override fun onStateChanged(state: AudioPlaybackManager.PlaybackState) = Unit
            override fun onPlaybackCompleted() {
                main.post { if (token == step) listen() }
            }
            override fun onPlaybackError(error: String) = onPlaybackCompleted()
        })
        playbackManager.play(path)
    }

    private fun handleAnswer(raw: String) {
        when (ConfirmationParser.parse(raw)) {
            ConfirmationParser.Answer.CONFIRMED -> confirm()
            ConfirmationParser.Answer.CANCELLED -> cancel()
            ConfirmationParser.Answer.AMBIGUOUS -> {
                if (++retries > config.maxConfirmationRetries) return fail(strings.getString(R.string.voice_no_response))
                pending?.let(::askConfirmation)
            }
        }
    }

    fun confirm() {
        val request = pending ?: return
        if (state != State.CONFIRMING) return
        endSpeech()
        val resolution = commandParser.resolve(request.transcript)
        val current = resolution.matches.singleOrNull()
        if (resolution.needsClarification() || resolution.needsTeach() || resolution.needsUserSelection() ||
            current == null || current.id != request.id || current.exactName != request.name) {
            return fail(strings.getString(R.string.nav_changed))
        }
        state = State.NAVIGATING
        callback?.onPerformingAction()
        val token = step
        cancelNavigation = navigation.navigate(request.action, request.name) { result ->
            main.post {
                if (token != step) return@post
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

    fun release() {
        callback = null
        reset()
    }

    private fun fail(reason: String) {
        reset()
        callback?.onFailure(reason)
    }

    private fun endSpeech() {
        // Invalidate queued recognition, synthesis and playback replies before stopping providers.
        step++
        main.removeCallbacks(timeout)
        speechRecognizer.stop()
        synthesisProvider.stop()
        playbackManager.setListener(null)
        playbackManager.stop()
    }

    private fun reset() {
        state = State.IDLE
        incomplete = null
        pending = null
        retries = 0
        endSpeech()
        playbackManager.release()
        cancelNavigation?.run()
        cancelNavigation = null
    }
}
