package `in`.saath.voice.backend

import com.google.gson.JsonParser
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.speech.SpeechFailure
import `in`.saath.voice.speech.wavHeader
import java.io.File
import java.util.Base64
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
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
    private val authority = HeldCertificate.Builder().addSubjectAlternativeName("127.0.0.1").build()
    private val certificate = authority.certificatePem().toByteArray()
    private val code = "64582371"
    private val pcm = wavHeader(16_000, 3200) + ByteArray(3200)
    private val healthy = """{"protocol":2,"status":"ok","speechAvailable":true}"""
    private val config = mock(SpeechConfiguration::class.java)
    private val client = BackendClient(config)
    private lateinit var connection: BackendConnectionManager

    @Before fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        val tls = HandshakeCertificates.Builder().heldCertificate(authority).build()
        server.useHttps(tls.sslSocketFactory(), false)
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        `when`(config.baseUrl).thenReturn("https://127.0.0.1:${server.port}/")
        `when`(config.timeoutMs).thenReturn(3_000)
        `when`(config.bulbulModel).thenReturn("bulbul:v3")
        connection = BackendConnectionManager(client, config)
    }

    @After fun tearDown() {
        client.useSession(null)
        server.shutdown()
        Dispatchers.resetMain()
    }

    @Test fun explicitPairingAndLocalSpeechUseTheDocumentedProtocol() = runBlocking {
        assertEquals("android", connection.state.value.provider)
        assertEquals(0, server.requestCount)
        server.enqueue(MockResponse().setBody(healthy))
        server.enqueue(MockResponse().setBody("""{"credential":"dummy"}"""))
        connection.connect(certificate, code)
        val state = withTimeout(5_000) { connection.state.first { !it.connecting } }
        assertTrue(state.paired)
        assertTrue(state.connected)
        assertEquals("saaras", state.provider)
        assertEquals("/health", server.takeRequest().path)
        val exchange = server.takeRequest()
        assertEquals("/pairing-credential", exchange.path)
        assertEquals("POST", exchange.method)
        assertEquals(code, exchange.getHeader("X-Pairing-Code"))

        val wav = File.createTempFile("test-input", ".wav")
        try {
            wav.writeBytes(pcm)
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

        server.enqueue(MockResponse().setBody("""{"audios":["${Base64.getEncoder().encodeToString(pcm)}"]}"""))
        val prompt = "বলুন \"হ্যাঁ\""
        val bytes = client.textToSpeechBulbul(prompt, "bn-IN", "priya", 1.0, "wav", 3_000)
            .get(5, TimeUnit.SECONDS)
        assertArrayEquals(pcm, bytes)
        val request = server.takeRequest()
        assertEquals("/text-to-speech", request.path)
        assertEquals("dummy", request.getHeader("X-Pairing-Credential"))
        val json = JsonParser.parseString(request.body.readUtf8()).asJsonObject
        assertEquals(prompt, json["text"].asString)
        assertEquals("bn-IN", json["target_language_code"].asString)
        assertEquals("bulbul:v3", json["model"].asString)

        assertEquals(4, server.requestCount)
        server.enqueue(MockResponse().setResponseCode(204))
        connection.disconnect()
        val revoke = server.takeRequest(3, TimeUnit.SECONDS)!!
        assertEquals("DELETE", revoke.method)
        assertEquals("/session", revoke.path)
        assertEquals("dummy", revoke.getHeader("X-Pairing-Credential"))
        assertFalse(connection.state.value.connected)
        assertTrue(connection.state.value.paired)
        assertEquals("android", connection.state.value.provider)
        assertThrows(ExecutionException::class.java) {
            client.textToSpeechBulbul("x", "hi-IN", "priya", 1.0, "wav", 3_000).get(5, TimeUnit.SECONDS)
        }
        assertEquals(5, server.requestCount)
        connection.unpair()
        assertFalse(connection.state.value.paired)
    }

    @Test fun placeholderBridgeNeverEnablesAnUnusableSpeechProvider() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"status":"ok"}"""))
        connection.connect(certificate, code)
        val state = withTimeout(5_000) { connection.state.first { !it.connecting } }
        assertFalse(state.connected)
        assertFalse(state.paired)
        assertTrue(state.failed)
        assertEquals("android", state.provider)
        assertEquals(1, server.requestCount)
    }

    @Test fun invalidProtocolCannotReceiveAPairingCode() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"protocol":2.5,"status":"ok","speechAvailable":"true"}"""))
        server.enqueue(MockResponse().setBody("""{"credential":"dummy"}"""))
        connection.connect(certificate, code)
        val failed = withTimeout(5000) { connection.state.first { !it.connecting } }
        assertEquals(BridgeIssue.INCOMPATIBLE, failed.issue)
        assertFalse(failed.connected)
        assertEquals(1, server.requestCount)
    }

    @Test fun errorWithCredentialCannotActivateSpeech() = runBlocking {
        server.enqueue(MockResponse().setBody(healthy))
        server.enqueue(MockResponse().setBody("""{"error":"denied","credential":"dummy"}"""))
        connection.connect(certificate, code)
        val failed = withTimeout(5000) { connection.state.first { !it.connecting } }
        assertEquals(BridgeIssue.INCOMPATIBLE, failed.issue)
        assertFalse(failed.connected)
        assertNull(client.current)
    }

    private fun authenticate() = runBlocking {
        server.enqueue(MockResponse().setBody(healthy))
        server.enqueue(MockResponse().setBody("""{"credential":"dummy"}"""))
        connection.connect(certificate, code)
        assertTrue(withTimeout(5000) { connection.state.first { !it.connecting } }.connected)
        assertEquals("/health", server.takeRequest().path)
        assertEquals("/pairing-credential", server.takeRequest().path)
    }

    @Test fun unpairCancelsInFlightSpeech() {
        authenticate()
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val pending = client.textToSpeechBulbul("x", "hi-IN", "priya", 1.0, "wav", 5_000)
        assertNotNull(server.takeRequest(3, TimeUnit.SECONDS))
        server.enqueue(MockResponse().setResponseCode(204))
        connection.unpair()
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            pending.get(3, TimeUnit.SECONDS)
        }
        assertTrue(pending.isCancelled)
    }

    @Test fun errorsAndRedirectsCannotBecomeCommands() {
        authenticate()
        val file = File.createTempFile("test-input", ".wav").apply { writeBytes(pcm) }
        try {
            server.enqueue(MockResponse().setBody("""{"error":"call Rishu"}"""))
            server.enqueue(MockResponse().setResponseCode(307).setHeader("Location", "/not-an-endpoint"))
            repeat(2) {
                assertThrows(ExecutionException::class.java) {
                    client.speechToTextMultipart(file, "hi-IN", "saaras:v4", "transcribe")
                        .get(5, TimeUnit.SECONDS)
                }
            }
            repeat(2) { assertEquals("/speech-to-text", server.takeRequest().path) }
            assertEquals(4, server.requestCount)
        } finally {
            file.delete()
        }
    }

    @Test fun conflictingTranscriptKeysCannotBeTreatedAsConsent() {
        authenticate()
        val file = File.createTempFile("test-input", ".wav").apply { writeBytes(pcm) }
        try {
            server.enqueue(MockResponse().setBody("""{"transcript":"no","transcript":"yes"}"""))
            val pending = client.speechToTextMultipart(file, "hi-IN", "saaras:v4", "transcribe")
            val failure = assertThrows(ExecutionException::class.java) { pending.get(5, TimeUnit.SECONDS) }
            assertEquals(SpeechFailure.INVALID_RESPONSE, SpeechFailure.from(failure))
            assertEquals(3, server.requestCount)
        } finally {
            file.delete()
        }
    }

    @Test fun invalidUtf8CannotBeRepairedIntoAnApproval() {
        authenticate()
        val file = File.createTempFile("test-input", ".wav").apply { writeBytes(pcm) }
        try {
            // An invalid key could hide an error while leaving the affirmative intact.
            val malformed = okio.Buffer().writeUtf8("{\"err").writeByte(0xff)
                .writeUtf8("or\":true,\"transcript\":\"yes\"}")
            server.enqueue(MockResponse().setBody(malformed))
            val pending = client.speechToTextMultipart(file, "bn-IN", "saaras:v4", "transcribe")
            val failure = assertThrows(ExecutionException::class.java) { pending.get(5, TimeUnit.SECONDS) }
            assertEquals(SpeechFailure.INVALID_RESPONSE, SpeechFailure.from(failure))
            assertTrue(connection.state.value.connected)
            assertEquals(3, server.requestCount)
        } finally {
            file.delete()
        }
    }

    @Test fun losingBridgeDuringSpeechPausesNewRequestsWithoutWaitingForMonitor() {
        authenticate()
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        val pending = client.textToSpeechBulbul("test", "hi-IN", "priya", 1.0, "wav", 3000)
        assertTrue(runCatching { pending.get(5, TimeUnit.SECONDS) }.isFailure)
        val lost = runBlocking { withTimeout(3000) { connection.state.first { !it.connected } } }
        assertEquals(BridgeIssue.UNREACHABLE, lost.issue)
        assertEquals("saaras", lost.provider)
        assertFalse(lost.speechReady)
        assertNull(client.current)
        val newRequest = client.textToSpeechBulbul("test", "hi-IN", "priya", 1.0, "wav", 3000)
        val failure = assertThrows(ExecutionException::class.java) { newRequest.get(5, TimeUnit.SECONDS) }
        assertEquals(SpeechFailure.DISCONNECTED, SpeechFailure.from(failure))
        assertEquals(3, server.requestCount)
    }

    @Test fun partialHttpResponseCannotBecomeAnApproval() {
        authenticate()
        val file = File.createTempFile("test-input", ".wav").apply { writeBytes(pcm) }
        try {
            server.enqueue(MockResponse().setResponseCode(206).setBody("""{"transcript":"yes"}"""))
            val pending = client.speechToTextMultipart(file, "hi-IN", "saaras:v4", "transcribe")
            val failure = assertThrows(ExecutionException::class.java) { pending.get(5, TimeUnit.SECONDS) }
            assertEquals(SpeechFailure.INVALID_RESPONSE, SpeechFailure.from(failure))
            assertEquals(3, server.requestCount)
            assertTrue(connection.state.value.connected)
        } finally {
            file.delete()
        }
    }

    @Test fun immediateRetryHeaderCannotReplayEitherBillableRequest() {
        authenticate()
        val file = File.createTempFile("test-input", ".wav").apply { writeBytes(pcm) }
        try {
            for (route in listOf("/speech-to-text", "/text-to-speech")) {
                server.enqueue(MockResponse().setResponseCode(503).setHeader("Retry-After", "0"))
                val pending = if (route == "/speech-to-text") {
                    client.speechToTextMultipart(file, "hi-IN", "saaras:v4", "transcribe")
                } else client.textToSpeechBulbul("test", "hi-IN", "priya", 1.0, "wav", 3000)
                val failure = assertThrows(ExecutionException::class.java) { pending.get(5, TimeUnit.SECONDS) }
                assertEquals(SpeechFailure.UNAVAILABLE, SpeechFailure.from(failure))
                assertEquals(route, server.takeRequest().path)
            }
            assertEquals(4, server.requestCount)
        } finally {
            file.delete()
        }
    }

    @Test fun wrongCertificateRejectsServerBeforeSharingPairingCode() = runBlocking {
        val other = HeldCertificate.Builder().addSubjectAlternativeName("127.0.0.1").build()
        connection.connect(other.certificatePem().toByteArray(), code)
        val failed = withTimeout(5000) { connection.state.first { !it.connecting } }
        assertEquals(BridgeIssue.CERTIFICATE, failed.issue)
        assertFalse(failed.paired)
        assertEquals(0, server.requestCount)
    }

    @Test fun configuredBridgeRejectingOldSessionRequiresFreshConsent() = runBlocking {
        authenticate()
        val stale = client.current!!
        server.enqueue(MockResponse().setResponseCode(401))
        val pending = client.textToSpeechBulbul("hi", "hi-IN", "priya", 1.0, "wav", 3000)
        assertTrue(runCatching { pending.get(5, TimeUnit.SECONDS) }.isFailure)
        val failed = withTimeout(5000) { connection.state.first { !it.connected } }
        assertEquals("saaras", failed.provider)
        assertFalse(failed.speechReady)
        assertEquals(BridgeIssue.EXPIRED, failed.issue)
        assertEquals("/text-to-speech", server.takeRequest().path)
        assertEquals(3, server.requestCount)
        authenticate()
        client.onSessionLost(stale, BridgeIssue.EXPIRED)
        client.onSessionLost(stale, BridgeIssue.UNREACHABLE)
        assertTrue(connection.state.value.connected)
        assertNotSame(stale, client.current)
    }

    @Test fun monitorNetworkLossAndFailedReconnectNeverSelectAndroid() = runBlocking {
        authenticate()
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        connection.setForeground(true)
        val lost = withTimeout(5000) { connection.state.first { !it.connected } }
        assertEquals(BridgeIssue.UNREACHABLE, lost.issue)
        assertEquals("saaras", lost.provider)
        assertFalse(lost.speechReady)
        assertNull(client.current)
        server.enqueue(MockResponse().setBody(healthy))
        server.enqueue(MockResponse().setResponseCode(401))
        connection.connect(certificate, code)
        val rejected = withTimeout(5000) { connection.state.first { !it.connecting } }
        assertEquals(BridgeIssue.CODE, rejected.issue)
        assertFalse(rejected.speechReady)
        assertEquals("saaras", rejected.provider)
        connection.disconnect()
        assertTrue(connection.state.value.speechReady)
        assertEquals("android", connection.state.value.provider)
    }

    @Test fun failedOrMalformedSessionCheckCannotKeepSpeechActive() = runBlocking {
        authenticate()
        server.enqueue(MockResponse().setBody("""{"active":"true","error":"expired"}"""))
        connection.setForeground(true)
        try {
            val lost = withTimeout(3000) { connection.state.first { !it.connected } }
            assertFalse(lost.speechReady)
            assertEquals(BridgeIssue.EXPIRED, lost.issue)
            assertNull(client.current)
        } finally {
            connection.setForeground(false)
        }
    }

    @Test fun unavailableSubscriptionDoesNotAttemptPairing() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"status":"ok","protocol":2,"speechAvailable":false}"""))
        connection.connect(certificate, code)
        assertEquals(BridgeIssue.UNCONFIGURED, withTimeout(5000) {
            connection.state.first { !it.connecting }
        }.issue)
        assertEquals(1, server.requestCount)
    }

    @Test fun foregroundRevalidatesAuthorizationWithoutSendingSpeech() = runBlocking {
        authenticate()
        server.enqueue(MockResponse().setResponseCode(401))
        connection.setForeground(true)
        assertEquals(BridgeIssue.EXPIRED, withTimeout(5000) {
            connection.state.first { !it.connected }
        }.issue)
        val check = server.takeRequest()
        assertEquals("GET", check.method)
        assertEquals("/session", check.path)
        assertEquals(3, server.requestCount)
    }
}
