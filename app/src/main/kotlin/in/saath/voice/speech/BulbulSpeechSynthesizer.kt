package `in`.saath.voice.speech

import android.content.Context
import `in`.saath.voice.backend.validatePromptWav
import java.io.File
import java.util.function.BooleanSupplier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

class BulbulSpeechSynthesizer @JvmOverloads constructor(
    context: Context,
    private val service: BulbulService,
    private val sessionCurrent: BooleanSupplier = BooleanSupplier { true }
) : SpeechSynthesisProvider {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    override fun getProviderName() = "bulbul"
    override fun isAvailable() = sessionCurrent.asBoolean

    @Synchronized
    override fun synthesize(text: String, listener: SpeechResultListener) {
        stop()
        job = scope.launch {
            var pending: File? = null
            try {
                val file = try {
                    if (!isAvailable()) throw SpeechException(SpeechFailure.DISCONNECTED)
                    val audio = runInterruptible { service.synthesize(text) }
                    ensureActive()
                    if (!isAvailable()) throw SpeechException(SpeechFailure.DISCONNECTED)
                    if (audio == null) throw SpeechException(SpeechFailure.INVALID_RESPONSE)
                    validatePromptWav(audio, requireSignal = true)
                    SpeechAudio.create(app, "saath_bulbul_").also {
                        pending = it
                        it.writeBytes(audio)
                    }
                } catch (error: Exception) {
                    // A cancelled dependency can throw CancellationException even while our owner is live.
                    synchronized(this@BulbulSpeechSynthesizer) {
                        if (isActive) listener.onFailure(SpeechFailure.from(error))
                    }
                    return@launch
                }
                synchronized(this@BulbulSpeechSynthesizer) {
                    if (!isActive) return@launch
                    if (isAvailable()) {
                        listener.onResult(file.absolutePath)
                        pending = null
                    } else listener.onFailure(SpeechFailure.DISCONNECTED)
                }
            } finally {
                pending?.let(SpeechAudio::discard)
            }
        }
    }

    @Synchronized
    override fun stop() {
        job?.cancel()
        job = null
    }
}
