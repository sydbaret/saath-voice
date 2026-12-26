package `in`.saath.voice.domain.interaction

import android.content.Context
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.MainThread
import `in`.saath.voice.R
import `in`.saath.voice.adapter.ConversationPrompts
import `in`.saath.voice.adapter.message
import `in`.saath.voice.audio.AudioPlaybackManager
import `in`.saath.voice.backend.BackendConnectionManager
import `in`.saath.voice.backend.BackendState
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.domain.Contact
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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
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
    worker: CoroutineDispatcher,
    private val backend: BackendConnectionManager?,
    private val owner: VoiceOwner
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
        worker: CoroutineDispatcher = Dispatchers.Default,
        backend: BackendConnectionManager? = null,
        owner: VoiceOwner = VoiceOwner()
    ) : this(context, speechRecognizer, commandParser, navigation, synthesisProvider, config,
        AndroidPromptAudio(context, playbackManager), clock, worker, backend, owner)

    interface InteractionCallback {
        fun onListening()
        fun onUnderstanding(raw: String)
        fun onIdentifyingContact(contactName: String)
        fun onQuestion(text: String, confirming: Boolean, options: PromptOptions) {
            if (confirming) onConfirmation(text) else onIdentifyingContact(text)
        }
        fun onConfirmation(prompt: String)
        fun onPhotoRecipient(person: Contact) {}
        fun onPerformingAction()
        fun onSuccess(result: String)
        fun onFailure(error: String)
        fun onCancelled()
        fun onReplyListening() {}
        /** Visual feedback only, from 0 (quiet) to 1 (loud). Some engines omit levels. */
        fun onInputLevel(level: Float) {}
        fun onTranscribing() {}
        fun onTapRequired(reason: String) {}
        fun onRecovery(reason: String, recovery: Recovery) = onFailure(reason)
    }

    private enum class State { IDLE, LISTENING, RESOLVING, CLARIFYING, CONFIRMING, VERIFYING, NAVIGATING }

    private val turn = VoiceTurn(clock)
    private var manual = false
    private var session: BackendState? = null
    private enum class ReplyProgress { WAITING, CAPTURING, DELIVERED }
    private var replyProgress: AtomicReference<ReplyProgress>? = null
    // A pending file delivery must run even after cancellation so the file can be discarded.
    private val fileDelivery = Handler(Looper.getMainLooper())
    private val scans = CoroutineScope(worker)
    private var scan: Job? = null
    private var strings = context
    private lateinit var prompts: ConversationPrompts
    private val main = Handler(Looper.getMainLooper())
    private var callback: InteractionCallback? = null
    private var state = State.IDLE
    private var conversation = Conversation()
    private var question = ""
    private var questionDirectory: List<Contact>? = null
    var options = PromptOptions()
        private set
    private var retries = 0
    private var clarifications = 0
    private var cancelNavigation: Runnable? = null
    private var step = 0L
    private val timeout = Runnable { expire() }

    fun setCallback(callback: InteractionCallback) {
        this.callback = callback
    }

    fun isIdle(): Boolean = state == State.IDLE

    fun setLanguage(code: String) {
        if (state != State.IDLE) {
            cancel()
        }
        config.setLanguageCode(code)
        recreateStrings()
    }

    private fun recreateStrings() {
        strings = context.createConfigurationContext(Configuration(context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(config.languageCode))
        })
        prompts = ConversationPrompts(strings, config)
    }

    fun start() {
        if (state != State.IDLE || callback == null) return
        recreateStrings()
        if (!PermissionManager.hasRecordAudio(context)) {
            callback?.onFailure(strings.getString(R.string.str_microphone_required))
            return
        }
        if (!context.canInteract()) return fail(strings.getString(R.string.safety_locked))
        session = backend?.state?.value
        if (session?.speechReady == false) return fail(strings.getString(SpeechFailure.DISCONNECTED.message), Recovery.SETTINGS)
        if (!owner.acquire(this)) return fail(strings.getString(SpeechFailure.BUSY.message))
        turn.start()
        state = State.LISTENING
        try {
            speechRecognizer.stop()
            synthesisProvider.stop()
            speechRecognizer.setLanguage(config.languageCode)
            listen()
        } catch (_: RuntimeException) {
            fail(strings.getString(R.string.speech_failed))
        }
    }

    /** Directory selections use the same approval and dispatch gates, without using speech. */
    internal fun review(person: Contact, action: CommandType) {
        if (state != State.IDLE || callback == null) return
        val selection = Conversation(person = person)
        if (action !in selection.availableActions()) return
        recreateStrings()
        manual = true
        if (!owner.acquire(this)) return fail(strings.getString(SpeechFailure.BUSY.message))
        val directory = commandParser.snapshot()
        if (directory.singleOrNull { it.id == person.id } != person) return fail(strings.getString(R.string.nav_changed))
        questionDirectory = directory
        conversation = selection.withAction(action)
        turn.start()
        advance()
    }

    private fun expire() {
        if (state == State.IDLE) return
        val message = when (state) {
            State.CONFIRMING, State.VERIFYING -> R.string.str_confirmation_timeout
            else -> R.string.voice_no_response
        }
        fail(strings.getString(message))
    }

    fun providerChanged() {
        if (!manual && state != State.IDLE && session != backend?.state?.value) {
            fail(strings.getString(SpeechFailure.DISCONNECTED.message), Recovery.SETTINGS)
        }
    }

    private fun current(token: Long): Boolean {
        if (token != step || state == State.IDLE) return false
        when {
            !turn.isLive() -> expire()
            !context.canInteract() -> fail(strings.getString(R.string.safety_locked))
            manual -> return true
            session != backend?.state?.value -> providerChanged()
            !PermissionManager.hasRecordAudio(context) -> fail(strings.getString(R.string.str_microphone_required), Recovery.PERMISSIONS)
            else -> return true
        }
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
        val progress = AtomicReference(ReplyProgress.WAITING)
        replyProgress = progress
        try {
            speechRecognizer.startListening(object : SpeechResultListener {
                private val transcript = AtomicReference<String?>()
                private val conflicting = AtomicBoolean()
                private val refused = AtomicBoolean()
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

                override fun onInputLevel(level: Float) {
                    if (!level.isFinite()) return
                    // A meter update must never start a reply or extend its deadline.
                    main.post {
                        if (token == step && ready && !transcribing && turn.isLive() && session == backend?.state?.value) {
                            callback?.onInputLevel(level.coerceIn(0f, 1f))
                        }
                    }
                }

                override fun onSpeechStarted() {
                    progress.compareAndSet(ReplyProgress.WAITING, ReplyProgress.CAPTURING)
                    main.post {
                        if (!current(token) || capturing || transcribing) return@post
                        capturing = true
                        turn.replyStarted()
                        if (phase(config.maxDurationMs.toLong())) showListening()
                    }
                }

                override fun onTranscribing() {
                    progress.compareAndSet(ReplyProgress.WAITING, ReplyProgress.CAPTURING)
                    main.post {
                        if (!current(token) || transcribing) return@post
                        transcribing = true
                        if (phase(config.timeoutMs + 1_000L)) callback?.onTranscribing()
                    }
                }

                override fun onResult(result: String) {
                    progress.set(ReplyProgress.DELIVERED)
                    if (ConfirmationParser.parse(result) == ConfirmationParser.Answer.CANCELLED) refused.set(true)
                    if (!transcript.compareAndSet(null, result)) {
                        if (transcript.get() != result) conflicting.set(true)
                        return
                    }
                    main.post {
                        if (!current(token)) return@post
                        if (conflicting.get()) {
                            if (refused.get()) cancel() else voiceFailed(strings.getString(SpeechFailure.UNCERTAIN.message))
                            return@post
                        }
                        endSpeech()
                        handleRequest(result.trim())
                    }
                }

                override fun onFailure(failure: SpeechFailure) {
                    progress.set(ReplyProgress.DELIVERED)
                    conflicting.set(true)
                    main.post { if (current(token)) voiceFailed(failure) }
                }

                override fun onError(error: String) {
                    progress.set(ReplyProgress.DELIVERED)
                    conflicting.set(true)
                    main.post {
                        if (!current(token)) return@post
                        val available = runCatching { speechRecognizer.isAvailable }.getOrDefault(false)
                        if (available) voiceFailed(strings.getString(R.string.speech_failed))
                        else voiceFailed(SpeechFailure.UNAVAILABLE)
                    }
                }
            })
        } catch (_: RuntimeException) {
            if (current(token)) voiceFailed(strings.getString(R.string.speech_failed))
        }
    }

    private fun handleRequest(raw: String) {
        val reply = state != State.LISTENING
        val content = if (reply) ConfirmationParser.correction(raw) else raw
        when (ConfirmationParser.parse(raw)) {
            ConfirmationParser.Answer.CANCELLED ->
                if (ConfirmationParser.parse(content) != ConfirmationParser.Answer.AMBIGUOUS) return cancel()
            ConfirmationParser.Answer.CONFIRMED -> if (state == State.CONFIRMING) return approve(spoken = true)
                else if (reply) return unclear()
            ConfirmationParser.Answer.AMBIGUOUS -> Unit
        }
        if (reply && ConfirmationParser.uncertain(raw)) return voiceFailed(strings.getString(SpeechFailure.UNCERTAIN.message))
        if (reply && ConfirmationParser.repeat(raw)) return repeatPrompt()
        if (state == State.CLARIFYING && options.people.isNotEmpty()) {
            val index = ConfirmationParser.ordinal(raw)
            if (index >= 0) {
                val choice = options.people.getOrNull(index) ?: return unclear()
                return selectContact(choice.id, spoken = true)
            }
        }

        val response = commandParser.parseTurn(content)
        if (response.action == CommandType.CANCEL || response.isNegated) return cancel()
        if (response.conflictingRecipients) {
            conversation = Conversation(action = response.action)
            return clarify(strings.getString(R.string.safety_one_person))
        }
        val hasPerson = response.contactName != null || response.relationship != null
        if (!hasPerson && response.action == CommandType.UNKNOWN) return unclear()
        if (!hasPerson) return reviseAction(response.action)

        // Invalidate the displayed answer before resolving a correction, including a slow scan.
        val token = step
        turn.revokeApproval()
        state = State.RESOLVING
        callback?.onUnderstanding(raw)
        if (!current(token)) return
        val action = response.action.takeUnless { it == CommandType.UNKNOWN } ?: conversation.action
        val query = response.copy(action = if (action == CommandType.UNKNOWN) CommandType.CALL else action)
        lookup(query) { result ->
            conversation = Conversation(action)
            when {
                result.needsClarification() -> clarify(strings.getString(R.string.safety_one_person))
                result.matches.isEmpty() && action == CommandType.UNKNOWN -> unclear()
                result.matches.isEmpty() -> fail(strings.getString(R.string.voice_contact_missing), Recovery.ADD_CONTACT)
                else -> {
                    conversation = conversation.withMatches(query, result.matches)
                    clarifications = 0
                    advance()
                }
            }
        }
    }

    private fun reviseAction(action: CommandType) {
        turn.revokeApproval()
        val prior = conversation
        val query = prior.query
        // Only FIND accepts substrings. Never silently promote one to an exact call.
        if (query?.action == CommandType.FIND && action != CommandType.FIND) {
            state = State.RESOLVING
            val exact = query.copy(action = action)
            lookup(exact) { result ->
                val selected = prior.person
                if (selected == null || selected !in result.matches) {
                    conversation = Conversation(action)
                } else {
                    conversation = prior.copy(action = action, query = exact, candidates = result.matches)
                }
                advance()
            }
        } else {
            conversation = prior.withAction(action)
            advance()
        }
    }

    private fun unclear() {
        if ("saaras" == speechRecognizer.providerName) {
            return voiceFailed(strings.getString(SpeechFailure.UNCERTAIN.message))
        }
        if (state == State.CONFIRMING) {
            if (++retries > config.maxConfirmationRetries) return fail(strings.getString(R.string.voice_no_response))
            return prompt(if (retries == 1) strings.getString(R.string.str_confirmation_retry) + " " + question else question)
        }
        if (state == State.CLARIFYING) return clarify(question)
        clarify(strings.getString(R.string.voice_repeat_request))
    }

    private fun advance() {
        retries = 0
        val person = conversation.person
        if (person?.exactName?.isBlank() == true) return fail(strings.getString(R.string.nav_changed))
        if (conversation.action == CommandType.CHOOSE_PHOTO && person != null) {
            // A spoken name only brings up the person's actions. Choosing and sharing
            // a photo each require an explicit tap after the voice turn has ended.
            if (!current(step)) return
            val directory = commandParser.snapshot()
            if (directory !== questionDirectory || directory.singleOrNull { it.id == person.id } != person) {
                return fail(strings.getString(R.string.nav_changed))
            }
            reset()
            callback?.onPhotoRecipient(person)
            return
        }
        val text = prompts.question(conversation)
        if (conversation.question != Conversation.Question.CONFIRM) return clarify(text)
        clarifications = 0
        state = State.CONFIRMING
        // The readback only includes the last four digits. An indistinguishable
        // spoken identity must be checked visually before any handoff.
        if (!manual && person != null && questionDirectory.orEmpty().any {
                it.id != person.id && Contact.normalized(it.exactName) == Contact.normalized(person.exactName) &&
                    it.whatsAppNumber?.takeLast(4) == person.whatsAppNumber?.takeLast(4)
            }) continueByTouch()
        prompt(text)
    }

    // Room publishes a new immutable list on every edit. Discard a background result if its
    // source was replaced, even when the old list happened to contain a single matching name.
    private fun lookup(command: InterpretedCommand, complete: (ResolutionResult) -> Unit) {
        val token = step
        val snapshot = commandParser.snapshot()
        if (questionDirectory != null && snapshot !== questionDirectory) return fail(strings.getString(R.string.nav_changed))
        questionDirectory = snapshot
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

    private fun clarify(text: String) {
        if (++clarifications > MAX_CLARIFICATIONS) return fail(strings.getString(R.string.msg_unknown_command))
        state = State.CLARIFYING
        prompt(text)
    }

    private fun replyInFlight() = replyProgress?.get()?.let { it != ReplyProgress.WAITING } == true

    // A touch choice can silence background noise before a transcript arrives.
    // A delivered result, including a queued cancellation, takes precedence.
    private fun answering() = (state == State.CONFIRMING || state == State.CLARIFYING) &&
        replyProgress?.get() != ReplyProgress.DELIVERED && current(step)

    fun repeatPrompt() {
        if (manual || replyInFlight() || !answering()) return
        endSpeech()
        prompt(question)
    }

    // Take a displayed question out of the speech pipeline before changing it.
    // Invalidate callbacks first, then stop both providers. Keep the original
    // request deadline and directory snapshot, never the previous approval.
    private fun continueByTouch() {
        turn.revokeApproval()
        endSpeech()
        if (!manual) cleanup { audio.release() }
        manual = true
        session = null
    }

    internal fun useTouch() {
        if (manual || (state != State.CONFIRMING && state != State.CLARIFYING) || !current(step)) return
        // A delivered reply could be a cancellation or a correction. Never
        // let it dispatch behind a menu or reuse its previous approval.
        if (replyProgress?.get() == ReplyProgress.DELIVERED) return cancel()
        continueByTouch()
        prompt(question)
    }

    fun chooseAction(action: CommandType) {
        if (!answering() || action !in options.actions) return
        continueByTouch()
        reviseAction(action)
    }

    fun changeRecipient() {
        if (!answering()) return
        continueByTouch()
        conversation = Conversation(action = conversation.action)
        clarifications = 0
        advance()
    }

    fun selectContact(contactId: String) = selectContact(contactId, spoken = false)

    private fun selectContact(contactId: String, spoken: Boolean) {
        if (state != State.CLARIFYING || !answering() || options.people.none { it.id == contactId }) return
        val directory = commandParser.snapshot()
        if (directory !== questionDirectory) return fail(strings.getString(R.string.nav_changed))
        val selection = if (conversation.candidates.isEmpty()) {
            val person = directory.singleOrNull { it.id == contactId } ?: return
            conversation.copy(person = person)
        } else conversation.select(contactId) ?: return
        if (spoken) endSpeech() else continueByTouch()
        conversation = selection
        clarifications = 0
        advance()
    }

    private fun prompt(text: String) {
        val token = ++step
        if (!phase(if (manual) VoiceTurn.MAX_SESSION_MS else config.timeoutMs + 1_000L)) return
        val currentDirectory = commandParser.snapshot()
        if (questionDirectory != null && questionDirectory !== currentDirectory) return fail(strings.getString(R.string.nav_changed))
        questionDirectory = currentDirectory
        question = text
        options = prompts.options(conversation, currentDirectory, token).copy(manual = manual)
        turn.beginPrompt(state == State.CONFIRMING)
        if (manual) turn.tapOnly()
        callback?.onQuestion(text, state == State.CONFIRMING, options)
        if (manual || !current(token)) return
        try {
            if (!synthesisProvider.isAvailable) return voiceFailed(strings.getString(SpeechFailure.PLAYBACK.message))
            synthesisProvider.synthesize(text, object : SpeechResultListener {
                override fun onResult(result: String) {
                    fileDelivery.post { if (current(token)) playPrompt(result) else audio.discard(result) }
                }
                override fun onFailure(failure: SpeechFailure) {
                    main.post { if (current(token)) voiceFailed(failure) }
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

    private fun voiceFailed(failure: SpeechFailure) {
        val recovery = when (failure) {
            SpeechFailure.PERMISSION -> Recovery.PERMISSIONS
            SpeechFailure.UNAVAILABLE, SpeechFailure.RECONNECT, SpeechFailure.DISCONNECTED,
            SpeechFailure.CREDITS, SpeechFailure.ACCESS -> Recovery.SETTINGS
            else -> Recovery.RETRY
        }
        voiceFailed(strings.getString(failure.message), recovery)
    }

    /** Keep the displayed request available to touch, never turn an audio error into permission to listen. */
    private fun voiceFailed(reason: String, recovery: Recovery = Recovery.RETRY) {
        if (state != State.CONFIRMING && state != State.CLARIFYING) return fail(reason, recovery)
        endSpeech()
        turn.tapOnly()
        if (phase(config.confirmationTimeoutMs.toLong())) callback?.onTapRequired(reason)
    }

    fun confirm() = approve(spoken = false)

    private fun approve(spoken: Boolean) {
        if (!spoken && replyInFlight()) return
        val request = conversation
        if (state != State.CONFIRMING || !current(step)) return
        if (!turn.consumeApproval(spoken, config.confirmationTimeoutMs.toLong())) {
            if (spoken) voiceFailed(strings.getString(SpeechFailure.NO_SPEECH.message))
            return
        }
        endSpeech()
        state = State.VERIFYING
        val query = request.query
        if (query == null) launchVerified(request)
        else lookup(query) { resolution ->
            if (resolution.matches != request.candidates) fail(strings.getString(R.string.nav_changed))
            else launchVerified(request)
        }
    }

    private fun launchVerified(request: Conversation) {
        val contact = request.person ?: return cancel()
        val directory = commandParser.snapshot()
        if (directory !== questionDirectory || directory.singleOrNull { it.id == contact.id } != contact ||
            request.question != Conversation.Question.CONFIRM) return fail(strings.getString(R.string.nav_changed))
        if (!current(step)) return
        state = State.NAVIGATING
        val token = step
        callback?.onPerformingAction()
        if (!current(token)) return
        // Dispatch must still be inside the answer deadline. Only the read-only observation
        // period may use the navigation budget after the intent has been dispatched.
        val confirmed = ConfirmedNavigation(request.action, contact) {
            step == token && state == State.NAVIGATING && conversation === request && turn.isLive() &&
                (manual || (session == backend?.state?.value && PermissionManager.hasRecordAudio(context))) &&
                directory === commandParser.snapshot() &&
                (contact.whatsAppNumber == null || directory.count { it.whatsAppNumber == contact.whatsAppNumber } == 1)
        }
        if (!confirmed.valid()) return fail(strings.getString(R.string.nav_changed))
        val handle = try {
            navigation.navigate(confirmed) { result ->
                main.post {
                    if (!current(token)) return@post
                    cancelNavigation = null
                    val message = strings.getString(result.message)
                    if (manual && !result.success) return@post fail(message)
                    reset()
                    if (result.success) callback?.onSuccess(message) else callback?.onFailure(message)
                }
            }
        } catch (_: RuntimeException) {
            if (current(token)) fail(strings.getString(R.string.nav_unavailable))
            return
        }
        if (!current(token)) return handle.run()
        cancelNavigation = handle
        phase(config.whatsAppTimeoutMs + 1_000L)
    }

    fun stop() = cancel()

    fun cancel() {
        if (state == State.IDLE) return
        reset()
        callback?.onCancelled()
    }

    fun cancelSelection() = cancel()

    fun release() {
        callback = null
        reset()
        scans.cancel()
    }

    private fun fail(reason: String, recovery: Recovery = Recovery.RETRY) {
        val route = if (manual) Recovery.CONTACTS else recovery
        reset()
        callback?.onRecovery(reason, route)
    }

    private fun endSpeech() {
        // Invalidate queued recognition, synthesis and playback replies before stopping providers.
        step++
        replyProgress = null
        main.removeCallbacksAndMessages(null)
        if (manual) return
        cleanup { speechRecognizer.stop() }
        cleanup { synthesisProvider.stop() }
        cleanup { audio.stop() }
    }

    private inline fun cleanup(stop: () -> Unit) {
        try {
            stop()
        } catch (_: RuntimeException) {
            // A dead provider cannot prevent release of the other independent resources.
        }
    }

    private fun reset() {
        state = State.IDLE
        session = null
        turn.cancel()
        scan?.cancel()
        scan = null
        conversation = Conversation()
        question = ""
        options = PromptOptions()
        questionDirectory = null
        retries = 0
        clarifications = 0
        endSpeech()
        if (!manual) cleanup { audio.release() }
        manual = false
        cleanup { cancelNavigation?.run() }
        cancelNavigation = null
        owner.release(this)
    }

    private companion object {
        const val MAX_CLARIFICATIONS = 2
        const val BACKGROUND_THRESHOLD = 32
    }
}
