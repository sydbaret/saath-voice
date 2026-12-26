package `in`.saath.voice.speech

import android.content.Context
import `in`.saath.voice.backend.BackendClient
import `in`.saath.voice.backend.BackendConnectionManager
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.language.LanguageManager
import java.util.function.BooleanSupplier

/** Read current settings at each request, including after returning from Settings. */
object SpeechProviderManager {
    fun recognition(
        context: Context,
        languages: LanguageManager,
        backend: BackendConnectionManager,
        config: SpeechConfiguration
    ): SpeechRecognizer = object : SpeechRecognizer {
        private var active: SpeechRecognizer? = null
        private var languageOverride: String? = null
        override fun getProviderName() = backend.state.value.provider
        override fun isAvailable() = backend.state.value.connected ||
            android.speech.SpeechRecognizer.isRecognitionAvailable(context)

        override fun configure(config: SpeechConfiguration) {
            setLanguage(config.languageCode)
        }

        override fun setLanguage(language: String) {
            languageOverride = language
        }

        override fun startListening(listener: SpeechResultListener) {
            stop()
            val state = backend.state.value
            val selected = selectRecognitionProvider(
                context, languages, config, backend.client, null, state.provider,
                sessionGuard(backend, state.generation)
            )
            languageOverride?.let(selected::setLanguage)
            active = selected
            selected.startListening(listener)
        }

        override fun stop() {
            active?.stop()
            active = null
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

        override fun getProviderName() = if (backend.state.value.connected) "bulbul" else "android"
        // Keep the prompt's session until playback finishes. A disconnect must not start a
        // new answer on a different recognition service without the user's knowledge.
        override fun isAvailable() = active?.isAvailable ?: true

        override fun synthesize(text: String, listener: SpeechResultListener) {
            stop()
            syncLanguage(languages, config)
            val state = backend.state.value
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
