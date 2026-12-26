package `in`.saath.voice.speech

import android.content.Context
import `in`.saath.voice.future.BulbulService
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

class BulbulSpeechSynthesizer(context: Context, private val service: BulbulService) : SpeechSynthesisProvider {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    override fun getProviderName() = "bulbul"
    override fun isAvailable() = true

    override fun synthesize(text: String, listener: SpeechResultListener) {
        stop()
        job = scope.launch {
            var pending: File? = null
            try {
                val audio = runInterruptible { service.synthesize(text) }
                if (audio == null || audio.isEmpty()) {
                    listener.onError("Empty audio generated")
                    return@launch
                }
                val file = File.createTempFile("saath_bulbul_", ".wav", app.cacheDir)
                pending = file
                file.writeBytes(audio)
                ensureActive()
                listener.onResult(file.absolutePath)
                pending = null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ensureActive()
                listener.onError("Synthesis failed")
            } finally {
                pending?.delete()
            }
        }
    }

    override fun stop() {
        job?.cancel()
        job = null
    }
}
