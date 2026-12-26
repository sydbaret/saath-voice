package `in`.saath.voice.backend

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import `in`.saath.voice.speech.MAX_WAV
import `in`.saath.voice.speech.SpeechException
import `in`.saath.voice.speech.SpeechFailure
import `in`.saath.voice.speech.validatePromptWav
import `in`.saath.voice.speech.wavHeader
import okhttp3.Interceptor
import okhttp3.Response
import okhttp3.ResponseBody
import retrofit2.Converter
import retrofit2.HttpException
import retrofit2.Retrofit
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.lang.reflect.Type
import java.util.Base64

/** Read each top-level field once. Gson's default tree adapter silently replaces an earlier
 * transcript or authorization field if the same key occurs twice. */
internal object BridgeResponseConverter : Converter.Factory() {
    override fun responseBodyConverter(type: Type, annotations: Array<Annotation>, retrofit: Retrofit):
        Converter<ResponseBody, JsonObject>? {
        if (type != JsonObject::class.java) return null
        return Converter { body ->
            // Protocol 2 uses UTF-8 JSON. A replacement character can hide a damaged error key.
            JsonReader(InputStreamReader(body.byteStream(), Charsets.UTF_8.newDecoder())).use { reader ->
                reader.strictness = Strictness.STRICT
                if (reader.peek() != JsonToken.BEGIN_OBJECT) throw SpeechException(SpeechFailure.INVALID_RESPONSE)
                reader.beginObject()
                val result = JsonObject()
                while (reader.hasNext()) {
                    val name = reader.nextName()
                    if (result.has(name)) throw SpeechException(SpeechFailure.INVALID_RESPONSE)
                    result.add(name, JsonParser.parseReader(reader))
                }
                reader.endObject()
                if (reader.peek() != JsonToken.END_DOCUMENT) throw SpeechException(SpeechFailure.INVALID_RESPONSE)
                result
            }
        }
    }
}

/** Application interceptor sees decompressed bytes, including responses with no Content-Length. */
internal class SpeechResponseLimit : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        val body = response.body ?: return response
        val limit = if (response.isSuccessful && response.request.url.encodedPath == "/text-to-speech") {
            12L * 1024 * 1024
        } else 64L * 1024
        try {
            // Retrofit treats every 2xx as success, including partial speech responses.
            val expected = if (response.request.method == "DELETE") 204 else 200
            if (response.isSuccessful && response.code != expected) {
                throw SpeechException(SpeechFailure.INVALID_RESPONSE)
            }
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
