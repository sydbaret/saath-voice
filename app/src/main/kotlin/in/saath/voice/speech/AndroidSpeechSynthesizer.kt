package `in`.saath.voice.speech

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.io.File
import java.io.IOException
import java.util.Locale

/** Android TTS renders to the same private, temporary WAV contract as Bulbul. */
internal class AndroidSpeechSynthesizer(
    context: Context,
    private val language: String
) : SpeechSynthesisProvider {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    private var output: File? = null
    private var generation = 0

    override fun isAvailable() = true
    override fun getProviderName() = "android"

    override fun synthesize(text: String, listener: SpeechResultListener) {
        stop()
        val id = generation
        fun finish(success: Boolean) {
            if (id != generation) return
            val file = output?.takeIf { success && it.length() > 0 }
            if (file != null) output = null
            stop()
            if (file != null) listener.onResult(file.absolutePath)
            else listener.onError("Speech playback unavailable for this language.")
        }

        val progress = object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                main.post { finish(true) }
            }
            @Deprecated("Required for older TTS engines")
            override fun onError(utteranceId: String?) {
                main.post { finish(false) }
            }
        }

        main.postDelayed({ finish(false) }, 10_000)
        try {
            engine = TextToSpeech(app) { status ->
                main.post {
                    if (id != generation) return@post
                    val tts = engine ?: return@post
                    try {
                        if (status != TextToSpeech.SUCCESS ||
                            tts.setLanguage(Locale.forLanguageTag(language)) < TextToSpeech.LANG_AVAILABLE
                        ) {
                            finish(false)
                            return@post
                        }
                        tts.setOnUtteranceProgressListener(progress)
                        val file = File.createTempFile("saath_tts_", ".wav", app.cacheDir)
                        output = file
                        val result = tts.synthesizeToFile(text, Bundle(), file, id.toString())
                        if (result != TextToSpeech.SUCCESS) finish(false)
                    } catch (_: IOException) {
                        finish(false)
                    } catch (_: RuntimeException) {
                        finish(false)
                    }
                }
            }
        } catch (_: RuntimeException) {
            finish(false)
        }
    }

    override fun stop() {
        generation++
        main.removeCallbacksAndMessages(null)
        engine?.stop()
        engine?.shutdown()
        engine = null
        output?.delete()
        output = null
    }
}
