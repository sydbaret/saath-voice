package `in`.saath.voice.speech

import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal const val MAX_WAV = 8 * 1024 * 1024

/** Check the actual file handed to MediaPlayer even if an Android engine skips its PCM callbacks. */
internal fun validAndroidPrompt(file: File): Boolean {
    val size = file.length()
    if (size !in 46L..MAX_WAV.toLong()) return false
    return try {
        val bytes = ByteArray(size.toInt())
        DataInputStream(file.inputStream()).use { input ->
            input.readFully(bytes)
            if (input.read() != -1) return false
        }
        validatePromptWav(bytes, requireSignal = true, androidOutput = true)
        true
    } catch (_: IOException) {
        false
    }
}

// A valid, silent PCM fixture may cross the transport boundary, but it cannot be
// used as a spoken question. Ignore non-audio metadata when checking the signal.
internal fun validatePromptWav(bytes: ByteArray, requireSignal: Boolean, androidOutput: Boolean = false) {
    fun invalid(): Nothing = throw SpeechException(SpeechFailure.INVALID_RESPONSE)
    if (bytes.size !in 46..MAX_WAV) invalid()
    val wav = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    fun tag(offset: Int) = String(bytes, offset, 4, Charsets.US_ASCII)
    if (tag(0) != "RIFF" || wav.getInt(4) != bytes.size - 8 || tag(8) != "WAVE") invalid()
    var position = 12
    var sampleRate = 0
    var audioBytes = 0
    var frameBytes = 0
    var bits = 0
    while (position < bytes.size) {
        if (bytes.size - position < 8) invalid()
        val id = tag(position)
        val size = wav.getInt(position + 4)
        position += 8
        if (size < 0 || size > bytes.size - position) invalid()
        when (id) {
            "fmt " -> {
                if (size < 16 || sampleRate != 0) invalid()
                sampleRate = wav.getInt(position + 4)
                val format = wav.getShort(position).toInt()
                val channels = wav.getShort(position + 2).toInt()
                bits = wav.getShort(position + 14).toInt()
                if (!androidOutput && (channels != 1 || bits != 16)) invalid()
                if (channels !in 1..2 || sampleRate !in 8_000..48_000) invalid()
                when (bits) {
                    8, 16 -> if (format != 1) invalid()
                    32 -> if (format != 3) invalid()
                    else -> invalid()
                }
                frameBytes = channels * bits / 8
                if (wav.getInt(position + 8) != sampleRate * frameBytes ||
                    wav.getShort(position + 12).toInt() != frameBytes) invalid()
            }
            "data" -> {
                if (frameBytes == 0 || audioBytes != 0 || size <= 0 || size % frameBytes != 0 ||
                    size > 90 * sampleRate * frameBytes) invalid()
                if (requireSignal) {
                    val samples = position until position + size
                    if (bits == 32) {
                        var signal = false
                        for (index in samples step 4) {
                            val sample = wav.getFloat(index)
                            if (!sample.isFinite()) invalid()
                            if (sample != 0f) signal = true
                        }
                        if (!signal) invalid()
                    } else {
                        val silence = if (bits == 8) Byte.MIN_VALUE else 0.toByte()
                        if (samples.all { bytes[it] == silence }) invalid()
                    }
                }
                audioBytes = size
            }
        }
        position += size + (size and 1)
    }
    if (position != bytes.size || audioBytes == 0) invalid()
}
