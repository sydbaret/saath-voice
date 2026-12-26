package `in`.saath.voice.speech

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import `in`.saath.voice.config.SpeechConfiguration
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One owner per recording. Only the IO coroutine touches AudioRecord and the WAV stream. */
class AudioRecorder(
    context: Context,
    private val config: SpeechConfiguration
) {
    interface Callback {
        fun onRecordingComplete(file: File)
        fun onError(error: String)
    }

    private val app = context.applicationContext
    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private var job: Job? = null
    private var callback: Callback? = null

    fun setCallback(callback: Callback) {
        this.callback = callback
    }

    fun start() {
        cancel()
        val listener = checkNotNull(callback)
        job = scope.launch {
            var pending: File? = null
            try {
                val file = withContext(Dispatchers.IO) {
                    val output = File.createTempFile("saath_input_", ".wav", app.cacheDir)
                    pending = output
                    record(output)
                    output
                }
                pending = null
                listener.onRecordingComplete(file)
            } catch (e: CancellationException) {
                throw e
            } catch (_: SecurityException) {
                listener.onError("Microphone permission required.")
            } catch (_: IOException) {
                listener.onError("Unable to record audio.")
            } catch (_: IllegalStateException) {
                listener.onError("Microphone unavailable.")
            } catch (_: IllegalArgumentException) {
                listener.onError("Invalid recording configuration.")
            } finally {
                pending?.delete()
            }
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
    }

    private suspend fun record(output: File) {
        val rate = config.sampleRate
        val minSize = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        require(minSize > 0)
        if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException()
        }
        // Read at most 50ms at once so cancellation doesn't block the next recording.
        val samples = ShortArray(rate / 20)
        val audio = AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(minSize, samples.size * 2))
        try {
            check(audio.state == AudioRecord.STATE_INITIALIZED)
            currentCoroutineContext().ensureActive()
            audio.startRecording()
            check(audio.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            val start = SystemClock.elapsedRealtime()
            val maxDuration = config.maxDurationMs.coerceIn(1_000, 30_000)
            // A buffered read can cross the deadline. Sarvam limits the WAV duration itself.
            var remaining = sampleLimit(rate, maxDuration)
            val pause = config.maxPauseMs.coerceAtLeast(250)
            val threshold = config.silenceThreshold
            var lastSpeech: Long? = null
            val bytes = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            RandomAccessFile(output, "rw").use { wav ->
                wav.seek(44)
                while (remaining > 0 && SystemClock.elapsedRealtime() - start < maxDuration) {
                    currentCoroutineContext().ensureActive()
                    val count = audio.read(samples, 0, minOf(samples.size, remaining))
                    if (count <= 0) throw IOException()
                    remaining -= count
                    bytes.clear()
                    bytes.asShortBuffer().put(samples, 0, count)
                    wav.write(bytes.array(), 0, count * 2)
                    val now = SystemClock.elapsedRealtime()
                    if (hasSpeech(samples, count, threshold)) {
                        lastSpeech = now
                    } else if (lastSpeech != null && now - lastSpeech >= pause) {
                        break
                    }
                }
                if (lastSpeech == null) throw IOException()
                val size = (wav.length() - 44).toInt()
                wav.seek(0)
                wav.write(wavHeader(rate, size))
            }
        } finally {
            try {
                if (audio.recordingState == AudioRecord.RECORDSTATE_RECORDING) audio.stop()
            } finally {
                audio.release()
            }
        }
    }
}

internal fun sampleLimit(sampleRate: Int, durationMs: Int): Int =
    (sampleRate.toLong() * durationMs / 1_000).toInt()

internal fun hasSpeech(samples: ShortArray, count: Int, threshold: Int): Boolean =
    (0 until count).any { abs(samples[it].toInt()) > threshold }

internal fun wavHeader(sampleRate: Int, size: Int): ByteArray =
    ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        .put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray())
        .putInt(16).putShort(1).putShort(1).putInt(sampleRate).putInt(sampleRate * 2)
        .putShort(2).putShort(16).put("data".toByteArray()).putInt(size).array()
