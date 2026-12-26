package `in`.saath.voice.speech

import android.content.Context
import `in`.saath.voice.backend.BackendClient
import `in`.saath.voice.backend.BackendConnectionManager
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.language.LanguageManager
import java.util.function.BooleanSupplier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Read current settings at each request, including after returning from Settings. */
object SpeechProviderManager {
    // Both Android recognition and the bridge recorder are acquired and released on main.
    // Teaching a nickname also uses this gate.
    private var microphone: SpeechRecognizer? = null

    fun recognition(
        context: Context,
        languages: LanguageManager,
        backend: BackendConnectionManager,
        config: SpeechConfiguration
    ): SpeechRecognizer = object : SpeechRecognizer {
        private var active: SpeechRecognizer? = null
        private var monitor: Job? = null
        private var languageOverride: String? = null
        override fun getProviderName() = backend.state.value.provider
        override fun isAvailable() = backend.state.value.let {
            it.speechReady && (it.connected || android.speech.SpeechRecognizer.isRecognitionAvailable(context))
        }

        override fun configure(config: SpeechConfiguration) {
            setLanguage(config.languageCode)
        }

        override fun setLanguage(language: String) {
            languageOverride = language
        }

        override fun startListening(listener: SpeechResultListener) {
            if (microphone != null) return listener.onFailure(SpeechFailure.BUSY)
            val state = backend.state.value
            if (!state.speechReady) return listener.onFailure(SpeechFailure.DISCONNECTED)
            val selected = selectRecognitionProvider(
                context, languages, config, backend.client, null, state.provider,
                sessionGuard(backend, state.generation)
            )
            languageOverride?.let(selected::setLanguage)
            active = selected
            microphone = selected
            monitor = CoroutineScope(Dispatchers.Main.immediate).launch {
                backend.state.first { it != state }
                if (active === selected) {
                    stop()
                    listener.onFailure(SpeechFailure.DISCONNECTED)
                }
            }
            try {
                selected.startListening(object : SpeechResultListener {
                    override fun onReadyForSpeech() = listener.onReadyForSpeech()
                    override fun onInputLevel(level: Float) {
                        if (active === selected && backend.state.value == state) listener.onInputLevel(level)
                    }
                    override fun onSpeechStarted() = listener.onSpeechStarted()
                    override fun onTranscribing() = listener.onTranscribing()
                    override fun onResult(result: String) = finish { listener.onResult(result) }
                    override fun onError(error: String) = finish { listener.onError(error) }
                    override fun onFailure(failure: SpeechFailure) = finish { listener.onFailure(failure) }

                    private fun finish(deliver: () -> Unit) {
                        if (active !== selected) return
                        stop()
                        if (backend.state.value == state) deliver()
                        else listener.onFailure(SpeechFailure.DISCONNECTED)
                    }
                })
            } catch (_: RuntimeException) {
                if (active === selected) {
                    stop()
                    listener.onFailure(SpeechFailure.UNAVAILABLE)
                }
            }
        }

        override fun stop() {
            val previous = active ?: return
            active = null
            monitor?.cancel()
            monitor = null
            if (microphone === previous) microphone = null
            previous.stop()
        }
    }

    @JvmStatic
    @JvmOverloads
    fun selectRecognitionProvider(
        context: Context,
        languages: LanguageManager,
        config: SpeechConfiguration,
        client: BackendClient,
        recorder: AudioRecorder?,
        provider: String = config.recognitionProvider,
        sessionCurrent: BooleanSupplier = BooleanSupplier { true }
    ): SpeechRecognizer {
        syncLanguage(languages, config)
        return when (provider) {
            "saaras" -> SaarasSpeechRecognizer(config, client, recorder ?: AudioRecorder(context, config), sessionCurrent)
            else -> AndroidSpeechRecognizer(context).apply { configure(config) }
        }
    }

    fun synthesis(
        context: Context,
        languages: LanguageManager,
        backend: BackendConnectionManager,
        config: SpeechConfiguration
    ): SpeechSynthesisProvider = object : SpeechSynthesisProvider {
        private var active: SpeechSynthesisProvider? = null

        override fun getProviderName() = if (backend.state.value.provider == "saaras") "bulbul" else "android"
        // Keep the prompt's session until playback finishes. A disconnect must not start a
        // new answer on a different recognition service without the user's knowledge.
        override fun isAvailable() = backend.state.value.speechReady && active?.isAvailable != false

        override fun synthesize(text: String, listener: SpeechResultListener) {
            stop()
            val state = backend.state.value
            if (!state.speechReady) return listener.onFailure(SpeechFailure.DISCONNECTED)
            syncLanguage(languages, config)
            val selected = if (state.connected) {
                val current = sessionGuard(backend, state.generation)
                BulbulSpeechSynthesizer(
                    context, BulbulServiceImpl(backend.client, config.languageCode, current), current
                )
            } else {
                AndroidSpeechSynthesizer(context, config.languageCode)
            }
            active = selected
            selected.synthesize(text, listener)
        }

        override fun stop() {
            active?.stop()
            active = null
        }
    }

    private fun sessionGuard(backend: BackendConnectionManager, generation: Long) = BooleanSupplier {
        val current = backend.state.value
        current.connected && current.generation == generation
    }

    private fun syncLanguage(languages: LanguageManager, config: SpeechConfiguration) {
        val code = languages.currentCode
        if (config.languageCode != "$code-IN") config.languageCode = code
    }
}
