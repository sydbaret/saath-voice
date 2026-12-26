package `in`.saath.voice.backend

import `in`.saath.voice.speech.SpeechException
import `in`.saath.voice.speech.SpeechFailure
import `in`.saath.voice.speech.silentWav
import java.nio.ByteBuffer
import java.nio.ByteOrder.LITTLE_ENDIAN
import java.util.Base64
import java.util.concurrent.CompletionException
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import retrofit2.HttpException

class SpeechResponseLimitTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun fakeResponse(path: String, status: Int, actual: Int, declared: Long = -1): Response {
        val client = OkHttpClient.Builder()
            .addInterceptor(SpeechResponseLimit())
            .addInterceptor { chain ->
                val body = Buffer().write(ByteArray(actual)).asResponseBody(null, declared)
                Response.Builder().protocol(Protocol.HTTP_1_1).request(chain.request())
                    .code(status).message("synthetic").body(body).build()
            }.build()
        return client.newCall(Request.Builder().url("https://example.invalid/$path").build()).execute()
    }

    @Test fun readsActualBytesBeforeJsonConversionEvenWithoutContentLength() {
        val jsonLimit = 64 * 1024
        fakeResponse("speech-to-text", 200, jsonLimit).use {
            assertEquals(jsonLimit, it.body!!.bytes().size)
        }
        listOf<() -> Response>(
            { fakeResponse("speech-to-text", 200, jsonLimit + 1) },
            { fakeResponse("health", 200, 0, jsonLimit + 1L) },
            { fakeResponse("text-to-speech", 402, jsonLimit + 1) },
            { fakeResponse("text-to-speech", 200, 12 * 1024 * 1024 + 1) },
            { fakeResponse("text-to-speech", 200, 0, 12L * 1024 * 1024 + 1) }
        ).forEach { send ->
            val failure = assertThrows(SpeechException::class.java) { send().close() }
            assertEquals(SpeechFailure.INVALID_RESPONSE, failure.failure)
        }
    }

    @Test fun acceptsOnlyTheSupportedRecordingProfileAndFullThirtySecondBudget() {
        val file = temporary.newFile()
        file.writeBytes(silentWav(480_000))
        validateRecording(file)
        assertEquals(960_044L, file.length())
        file.writeBytes(silentWav(480_001))
        assertEquals(SpeechFailure.TOO_LARGE, assertThrows(SpeechException::class.java) {
            validateRecording(file)
        }.failure)
        for (bytes in listOf(silentWav(10, 22_050), silentWav(0), silentWav().copyOf(79), silentWav().copyOf(78))) {
            file.writeBytes(bytes)
            assertEquals(SpeechFailure.INVALID_RESPONSE, assertThrows(SpeechException::class.java) {
                validateRecording(file)
            }.failure)
        }
    }

    private fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    @Test fun acceptsPaddedMetadataAndSupportedDurationAndSampleRateBounds() {
        val audio = silentWav(720_000, 8_000)
        val withMetadata = audio + byteArrayOf(74, 85, 78, 75, 1, 0, 0, 0, 42, 0)
        ByteBuffer.wrap(withMetadata).order(LITTLE_ENDIAN).putInt(4, withMetadata.size - 8)
        assertArrayEquals(withMetadata, decodePrompt(encode(withMetadata)))
        val fastest = silentWav(1, 48_000)
        assertArrayEquals(fastest, decodePrompt(encode(fastest)))
    }

    @Test fun rejectsMalformedBase64TruncatedAudioInvalidChunksAndExcessDuration() {
        val bad = listOf(
            "????", "not encoded",
            encode("RIFFtestWAVE".toByteArray()),
            encode(silentWav().copyOf(96)),
            encode(silentWav(0)),
            encode(silentWav(10, 7999)),
            encode(silentWav(10, 48001)),
            encode(silentWav(720_001, 8_000)),
            encode(silentWav().apply { this[22] = 2 }),
            encode(silentWav().apply { this[34] = 8 }),
            encode(silentWav().apply { this[40] = 1 }),
            encode(silentWav().apply { this[43] = -1 })
        )
        bad.forEach { value ->
            val failure = assertThrows(SpeechException::class.java) { decodePrompt(value) }
            assertEquals(SpeechFailure.INVALID_RESPONSE, failure.failure)
        }
        assertThrows(SpeechException::class.java) { decodePrompt("A".repeat(11_184_816)) }
    }

    @Test fun onlyHttpStatusAndDocumentedMachineCodesDetermineTheFailure() {
        fun classify(status: Int, code: String = "?"): SpeechFailure {
            val json = """{"error":{"code":"$code","message":"401 429 NO_SPEECH"}}"""
            val http = HttpException(retrofit2.Response.error<String>(status, json.toResponseBody()))
            val error = CompletionException(SpeechException(http.speechFailure()))
            return SpeechFailure.from(error)
        }
        assertEquals(SpeechFailure.RECONNECT, classify(401))
        assertEquals(SpeechFailure.CREDITS, classify(402))
        assertEquals(SpeechFailure.ACCESS, classify(403))
        assertEquals(SpeechFailure.TOO_LARGE, classify(413))
        assertEquals(SpeechFailure.NO_SPEECH, classify(422, "NO_SPEECH"))
        assertEquals(SpeechFailure.INPUT_REJECTED, classify(422, "SPEECH_INPUT_REJECTED"))
        assertEquals(SpeechFailure.INVALID_RESPONSE, classify(422))
        assertEquals(SpeechFailure.LOCAL_LIMIT, classify(429, "LOCAL_RATE_LIMITED"))
        assertEquals(SpeechFailure.VENDOR_LIMIT, classify(429, "RATE_LIMITED"))
        assertEquals(SpeechFailure.INVALID_RESPONSE, classify(502, "INVALID_SPEECH_RESPONSE"))
        assertEquals(SpeechFailure.UNAVAILABLE, classify(503))
        assertEquals(SpeechFailure.TIMEOUT, classify(504))
        assertEquals(SpeechFailure.NETWORK, classify(500))
    }
}
