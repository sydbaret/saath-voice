package `in`.saath.voice.speech

import android.content.Context
import android.media.AudioFormat
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Android TTS renders to the same private, temporary WAV contract as Bulbul. */
internal class AndroidSpeechSynthesizer(
    context: Context,
    private val language: String,
    private val io: CoroutineDispatcher = Dispatchers.IO
) : SpeechSynthesisProvider {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    private var output: File? = null
    private var validation: Job? = null
    private var generation = 0

    override fun isAvailable() = true
    override fun getProviderName() = "android"

    override fun synthesize(text: String, listener: SpeechResultListener) {
        stop()
        val id = generation
        fun finish(success: Boolean, failure: SpeechFailure = SpeechFailure.PLAYBACK) {
            if (id != generation) return
            val file = output?.takeIf { success && it.length() > 44 }
            if (file != null) output = null
            stop()
            if (file != null) listener.onResult(file.absolutePath)
            else listener.onFailure(failure)
        }

        val progress = object : UtteranceProgressListener() {
            // Some Android engines supply raw PCM as well as the file. Explicit
            // digital silence is a failed prompt even when the engine says done.
            @Volatile private var silence: Byte? = null
            @Volatile private var receivedSignal = false
            override fun onBeginSynthesis(utteranceId: String?, sampleRateInHz: Int, audioFormat: Int, channelCount: Int) {
                if (utteranceId != id.toString()) return
                silence = when (audioFormat) {
                    AudioFormat.ENCODING_PCM_16BIT -> 0
                    AudioFormat.ENCODING_PCM_8BIT -> Byte.MIN_VALUE
                    else -> null
                }
            }
            override fun onAudioAvailable(utteranceId: String?, audio: ByteArray?) {
                val zero = silence ?: return
                if (utteranceId == id.toString() && audio?.any { it != zero } == true) receivedSignal = true
            }
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                val valid = utteranceId == id.toString() && (silence == null || receivedSignal)
                main.post {
                    if (id != generation || validation != null) return@post
                    val file = output
                    if (!valid || file == null) return@post finish(false)
                    validation = CoroutineScope(Dispatchers.Main.immediate).launch {
                        finish(withContext(io) { validAndroidPrompt(file) })
                    }
                }
            }
            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                main.post { finish(false) }
            }
            @Deprecated("Required for older TTS engines")
            override fun onError(utteranceId: String?) {
                main.post { finish(false) }
            }
        }

        main.postDelayed({ finish(false, SpeechFailure.TIMEOUT) }, 10_000)
        try {
            engine = TextToSpeech(app) { status ->
                main.post {
                    // Some services can repeat the initialization callback after a reconnect.
                    // Never overwrite a prompt or submit a second synthesis.
                    if (id != generation || output != null) return@post
                    val tts = engine ?: return@post
                    try {
                        if (status != TextToSpeech.SUCCESS ||
                            tts.setLanguage(Locale.forLanguageTag(language)) < TextToSpeech.LANG_AVAILABLE
                        ) {
                            finish(false)
                            return@post
                        }
                        tts.setOnUtteranceProgressListener(progress)
                        val file = SpeechAudio.create(app, "saath_tts_")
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
        validation?.cancel()
        validation = null
        main.removeCallbacksAndMessages(null)
        val previous = engine
        engine = null
        try {
            previous?.stop()
        } catch (_: RuntimeException) {
            // An engine can disappear during a request. Still release the binding and file.
        }
        try {
            previous?.shutdown()
        } catch (_: RuntimeException) {
            // A disconnected engine may already have unbound.
        }
        output?.let(SpeechAudio::discard)
        output = null
    }
}
