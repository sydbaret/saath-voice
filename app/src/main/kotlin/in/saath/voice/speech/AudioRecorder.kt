package `in`.saath.voice.speech

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import `in`.saath.voice.config.SpeechConfiguration
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class AudioRecorder(context: Context, private val config: SpeechConfiguration) {
    interface Callback {
        fun onReadyForSpeech()
        fun onInputLevel(level: Float) {}
        fun onSpeechStarted()
        fun onRecordingComplete(file: File)
        fun onFailure(error: SpeechFailure)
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
        callback = null
        job = scope.launch {
            var pending: File? = null
            try {
                val file = withContext(Dispatchers.IO) {
                    val output = SpeechAudio.create(app, "saath_input_")
                    pending = output
                    capturePcm(output, config, { Microphone(app) }, onReadyForSpeech = {
                        withContext(Dispatchers.Main.immediate) { listener.onReadyForSpeech() }
                    }, onInputLevel = { level ->
                        // Dispatch as a child of this capture without blocking the audio reader on UI frames.
                        launch(Dispatchers.Main.immediate) { listener.onInputLevel(level) }
                    }) {
                        withContext(Dispatchers.Main.immediate) { listener.onSpeechStarted() }
                    }
                    output
                }
                listener.onRecordingComplete(file)
                pending = null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                ensureActive()
                listener.onFailure(when (failure) {
                    is SecurityException -> SpeechFailure.PERMISSION
                    is SpeechException -> failure.failure
                    else -> SpeechFailure.BUSY
                })
            } finally {
                pending?.let(SpeechAudio::discard)
            }
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
    }
}

internal interface PcmInput : Closeable {
    fun start()
    fun read(destination: ShortArray, limit: Int): Int
}

private const val RATE = 16_000
private const val FRAME = RATE / 20
private val microphoneOwner = Mutex()

private class Microphone(app: Context) : PcmInput {
    private val audio: AudioRecord

    init {
        val minimum = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        require(minimum > 0)
        if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException()
        }
        audio = AudioRecord(MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum, FRAME * 2))
    }

    override fun start() {
        check(audio.state == AudioRecord.STATE_INITIALIZED)
        audio.startRecording()
        check(audio.recordingState == AudioRecord.RECORDSTATE_RECORDING)
    }

    override fun read(destination: ShortArray, limit: Int): Int =
        audio.read(destination, 0, limit, AudioRecord.READ_NON_BLOCKING)

    override fun close() {
        try {
            if (audio.recordingState == AudioRecord.RECORDSTATE_RECORDING) audio.stop()
        } finally {
            audio.release()
        }
    }
}

/** The same owner protects all recorder instances, including a restart while cancellation unwinds. */
internal suspend fun capturePcm(
    output: File,
    config: SpeechConfiguration,
    open: () -> PcmInput,
    now: () -> Long = SystemClock::elapsedRealtime,
    onReadyForSpeech: suspend () -> Unit = {},
    onInputLevel: (Float) -> Unit = {},
    onSpeechStarted: suspend () -> Unit
) = microphoneOwner.withLock {
    val duration = config.maxDurationMs.coerceIn(1_000, 30_000)
    val pause = config.maxPauseMs.coerceIn(250, 2_000)
    val threshold = config.silenceThreshold
    val samples = ShortArray(FRAME)
    val meter = InputMeter(onInputLevel)
    val bytes = ByteBuffer.allocate(FRAME * 2).order(ByteOrder.LITTLE_ENDIAN)
    val pcm = bytes.asShortBuffer()
    var remaining = sampleLimit(RATE, duration)
    var lastSpeech: Long? = null

    open().use { audio ->
        currentCoroutineContext().ensureActive()
        audio.start()
        val start = now()
        onReadyForSpeech()
        RandomAccessFile(output, "rw").use { wav ->
            wav.setLength(0)
            wav.seek(44)
            while (remaining > 0 && now() - start < duration) {
                currentCoroutineContext().ensureActive()
                val limit = minOf(samples.size, remaining)
                val count = runInterruptible { audio.read(samples, limit) }
                if (count !in 0..limit) throw IOException("Invalid audio read")
                if (count == 0) {
                    delay(10)
                    continue
                }
                remaining -= count
                pcm.clear()
                pcm.put(samples, 0, count)
                wav.write(bytes.array(), 0, count * 2)
                val at = now()
                val previous = lastSpeech
                if (hasSpeech(samples, count, threshold)) {
                    if (previous == null) onSpeechStarted()
                    lastSpeech = at
                } else if (previous != null && at - previous >= pause) break
                meter.update(samples, count)
            }
            if (lastSpeech == null) throw SpeechException(SpeechFailure.NO_SPEECH)
            val size = (wav.length() - 44).toInt()
            wav.seek(0)
            wav.write(wavHeader(RATE, size))
        }
    }
}

// Non-blocking reads can be very short. Combine them into 50 ms RMS windows, independent
// of the speech detector. Map -54 to -12 dBFS to the visible range of the waveform.
private class InputMeter(private val report: (Float) -> Unit) {
    private var energy = 0L
    private var length = 0

    fun update(samples: ShortArray, count: Int) {
        for (index in 0 until count) {
            val value = samples[index].toInt()
            energy += value * value
            if (++length == FRAME) {
                val db = 10 * log10(energy / (FRAME * 32768.0 * 32768.0))
                report(((db + 54) / 42).toFloat().coerceIn(0f, 1f))
                length = 0
                energy = 0L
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
