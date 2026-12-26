package `in`.saath.voice.backend

import com.google.gson.JsonParser
import `in`.saath.voice.config.SpeechConfiguration
import java.io.File
import java.net.InetAddress
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

@OptIn(ExperimentalCoroutinesApi::class)
class BackendClientTest {
    private val server = MockWebServer()
    private val config = mock(SpeechConfiguration::class.java)
    private val client = BackendClient(config)
    private lateinit var connection: BackendConnectionManager

    @Before fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        `when`(config.baseUrl).thenReturn("http://127.0.0.1:${server.port}/")
        `when`(config.timeoutMs).thenReturn(3_000)
        `when`(config.bulbulModel).thenReturn("bulbul:v3")
        connection = BackendConnectionManager(client, config)
    }

    @After fun tearDown() {
        connection.unpair()
        server.shutdown()
        Dispatchers.resetMain()
    }

    @Test fun explicitPairingAndLocalSpeechUseTheDocumentedProtocol() = runBlocking {
        assertEquals("android", connection.state.value.provider)
        assertEquals(0, server.requestCount)
        server.enqueue(MockResponse().setBody("""{"status":"ok","speechAvailable":true}"""))
        server.enqueue(MockResponse().setBody("""{"credential":"dummy"}"""))
        connection.connect()
        val state = withTimeout(5_000) { connection.state.first { !it.connecting } }
        assertTrue(state.paired)
        assertTrue(state.connected)
        assertEquals("saaras", state.provider)
        assertEquals("/health", server.takeRequest().path)
        assertEquals("/pairing-credential", server.takeRequest().path)

        val wav = File.createTempFile("test-input", ".wav")
        try {
            wav.writeText("RIFF")
            server.enqueue(MockResponse().setBody("""{"transcript":"খুলে দাও"}"""))
            val result = client.speechToTextMultipart(wav, "bn-IN", "saaras:v4", "transcribe")
                .get(5, TimeUnit.SECONDS)
            assertEquals("খুলে দাও", JsonParser.parseString(result).asJsonObject["transcript"].asString)
            val request = server.takeRequest()
            assertEquals("/speech-to-text", request.path)
            assertEquals("dummy", request.getHeader("X-Pairing-Credential"))
            assertTrue(request.getHeader("Content-Type")!!.contains("multipart/form-data; boundary="))
            val multipart = request.body.readUtf8()
            for (value in listOf("bn-IN", "saaras:v4", "transcribe", "audio/wav", "RIFF")) {
                assertTrue(multipart.contains(value))
            }
        } finally {
            wav.delete()
        }

        server.enqueue(MockResponse().setBody("""{"audios":["UklGRg=="]}"""))
        val prompt = "বলুন \"হ্যাঁ\""
        val bytes = client.textToSpeechBulbul(prompt, "bn-IN", "priya", 1.0, "wav", 3_000)
            .get(5, TimeUnit.SECONDS)
        assertArrayEquals("RIFF".toByteArray(), bytes)
        val request = server.takeRequest()
        assertEquals("/text-to-speech", request.path)
        assertEquals("dummy", request.getHeader("X-Pairing-Credential"))
        val json = JsonParser.parseString(request.body.readUtf8()).asJsonObject
        assertEquals(prompt, json["text"].asString)
        assertEquals("bn-IN", json["target_language_code"].asString)
        assertEquals("bulbul:v3", json["model"].asString)

        connection.disconnect()
        assertFalse(connection.state.value.connected)
        assertTrue(connection.state.value.paired)
        assertEquals("android", connection.state.value.provider)
        assertThrows(ExecutionException::class.java) {
            client.textToSpeechBulbul("x", "hi-IN", "priya", 1.0, "wav", 3_000).get(5, TimeUnit.SECONDS)
        }
        assertEquals(4, server.requestCount)
        connection.unpair()
        assertFalse(connection.state.value.paired)
    }

    @Test fun placeholderBridgeNeverEnablesAnUnusableSpeechProvider() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"status":"ok"}"""))
        connection.connect()
        val state = withTimeout(5_000) { connection.state.first { !it.connecting } }
        assertFalse(state.connected)
        assertFalse(state.paired)
        assertTrue(state.failed)
        assertEquals("android", state.provider)
        assertEquals(1, server.requestCount)
    }

    @Test fun unpairCancelsInFlightSpeech() {
        client.useSession("dummy")
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val pending = client.textToSpeechBulbul("x", "hi-IN", "priya", 1.0, "wav", 5_000)
        assertNotNull(server.takeRequest(3, TimeUnit.SECONDS))
        connection.unpair()
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            pending.get(3, TimeUnit.SECONDS)
        }
        assertTrue(pending.isCancelled)
    }

    @Test fun errorsAndRedirectsCannotBecomeCommands() {
        client.useSession("dummy")
        val file = File.createTempFile("test-input", ".wav")
        try {
            server.enqueue(MockResponse().setBody("""{"error":"call Rishu"}"""))
            server.enqueue(MockResponse().setResponseCode(307).setHeader("Location", "/not-an-endpoint"))
            repeat(2) {
                assertThrows(ExecutionException::class.java) {
                    client.speechToTextMultipart(file, "hi-IN", "saaras:v4", "transcribe")
                        .get(5, TimeUnit.SECONDS)
                }
            }
            assertEquals(2, server.requestCount)
        } finally {
            file.delete()
        }
    }
}
