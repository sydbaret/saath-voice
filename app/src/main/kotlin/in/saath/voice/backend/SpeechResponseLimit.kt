package `in`.saath.voice.backend

import com.google.gson.JsonParser
import `in`.saath.voice.speech.SpeechException
import `in`.saath.voice.speech.SpeechFailure
import `in`.saath.voice.speech.wavHeader
import okhttp3.Interceptor
import okhttp3.Response
import retrofit2.HttpException
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

/** Application interceptor sees decompressed bytes, including responses with no Content-Length. */
internal class SpeechResponseLimit : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        val body = response.body ?: return response
        val limit = if (response.isSuccessful && response.request.url.encodedPath == "/text-to-speech") {
            12L * 1024 * 1024
        } else 64L * 1024
        try {
            // Probe at most one byte above the cap before Retrofit or its error converter reads the body.
            if (body.contentLength() > limit || body.source().request(limit + 1)) {
                throw SpeechException(SpeechFailure.INVALID_RESPONSE)
            }
            return response
        } catch (failure: IOException) {
            response.close()
            throw failure
        }
    }
}

internal fun HttpException.speechFailure(): SpeechFailure {
    val errorCode = runCatching {
        response()?.errorBody()?.use {
            JsonParser.parseString(it.string()).asJsonObject.getAsJsonObject("error")?.get("code")?.asString
        }
    }.getOrNull()
    return when (code()) {
        401 -> SpeechFailure.RECONNECT
        402 -> SpeechFailure.CREDITS
        403 -> SpeechFailure.ACCESS
        408, 504 -> SpeechFailure.TIMEOUT
        413 -> SpeechFailure.TOO_LARGE
        400, 415, 422 -> when {
            code() == 422 && errorCode == "NO_SPEECH" -> SpeechFailure.NO_SPEECH
            errorCode == "SPEECH_INPUT_REJECTED" -> SpeechFailure.INPUT_REJECTED
            else -> SpeechFailure.INVALID_RESPONSE
        }
        429 -> if (errorCode == "LOCAL_RATE_LIMITED") SpeechFailure.LOCAL_LIMIT else SpeechFailure.VENDOR_LIMIT
        503 -> SpeechFailure.UNAVAILABLE
        502 -> if (errorCode == "INVALID_SPEECH_RESPONSE") SpeechFailure.INVALID_RESPONSE else SpeechFailure.NETWORK
        in 400..499 -> SpeechFailure.INVALID_RESPONSE
        else -> SpeechFailure.NETWORK
    }
}

internal fun validateRecording(file: File) {
    // 30 s mono PCM at 16 kHz leaves > 80 KiB of the bridge's 1 MiB for multipart headers.
    val length = file.length()
    if (length > 960_044L) throw SpeechException(SpeechFailure.TOO_LARGE)
    if (length <= 44L || length % 2L != 0L) throw SpeechException(SpeechFailure.INVALID_RESPONSE)
    val expected = wavHeader(16_000, length.toInt() - 44)
    val bytes = ByteArray(44)
    file.inputStream().use { java.io.DataInputStream(it).readFully(bytes) }
    if (!bytes.contentEquals(expected)) throw SpeechException(SpeechFailure.INVALID_RESPONSE)
}

private const val MAX_WAV = 8 * 1024 * 1024

internal fun decodePrompt(value: String): ByteArray {
    fun invalid(): Nothing = throw SpeechException(SpeechFailure.INVALID_RESPONSE)
    if (value.isEmpty() || value.length % 4 != 0 || value.length > ((MAX_WAV + 2) / 3) * 4) invalid()
    val bytes = try {
        Base64.getDecoder().decode(value)
    } catch (_: IllegalArgumentException) {
        invalid()
    }
    validatePromptWav(bytes, requireSignal = false)
    return bytes
}

// A valid, silent PCM fixture may cross the transport boundary, but it cannot be
// used as a spoken question. Ignore non-audio metadata when checking the signal.
internal fun validatePromptWav(bytes: ByteArray, requireSignal: Boolean) {
    fun invalid(): Nothing = throw SpeechException(SpeechFailure.INVALID_RESPONSE)
    if (bytes.size !in 46..MAX_WAV) invalid()
    val wav = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    fun tag(offset: Int) = String(bytes, offset, 4, Charsets.US_ASCII)
    if (tag(0) != "RIFF" || wav.getInt(4) != bytes.size - 8 || tag(8) != "WAVE") invalid()
    var position = 12
    var sampleRate = 0
    var audioBytes = 0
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
                if (sampleRate !in 8_000..48_000 || wav.getShort(position).toInt() != 1 ||
                    wav.getShort(position + 2).toInt() != 1 || wav.getInt(position + 8) != sampleRate * 2 ||
                    wav.getShort(position + 12).toInt() != 2 || wav.getShort(position + 14).toInt() != 16) invalid()
            }
            "data" -> {
                if (sampleRate == 0 || audioBytes != 0 || size <= 0 || size % 2 != 0 ||
                    size > 90 * sampleRate * 2) invalid()
                if (requireSignal && (position until position + size).all { bytes[it] == 0.toByte() }) invalid()
                audioBytes = size
            }
        }
        position += size + (size and 1)
    }
    if (position != bytes.size || audioBytes == 0) invalid()
}
