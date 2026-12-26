package `in`.saath.voice.speech

import android.content.Context
import `in`.saath.voice.backend.BackendClient
import `in`.saath.voice.backend.BackendConnectionManager
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.future.BulbulServiceImpl
import `in`.saath.voice.language.LanguageManager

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
            val selected = selectRecognitionProvider(
                context, languages, config, backend.client, AudioRecorder(context, config), providerName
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
        recorder: AudioRecorder,
        provider: String = config.recognitionProvider
    ): SpeechRecognizer {
        config.languageCode = languages.currentCode
        return when (provider) {
            "saaras" -> SaarasSpeechRecognizer(config, client, recorder)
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
        override fun isAvailable() = true

        override fun synthesize(text: String, listener: SpeechResultListener) {
            stop()
            config.languageCode = languages.currentCode
            val selected = if (backend.state.value.connected) {
                BulbulSpeechSynthesizer(context, BulbulServiceImpl(backend.client, config.languageCode))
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
}
