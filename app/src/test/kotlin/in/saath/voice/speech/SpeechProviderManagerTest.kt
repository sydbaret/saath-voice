package `in`.saath.voice.speech

import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import `in`.saath.voice.backend.BackendClient
import `in`.saath.voice.backend.BackendConnectionManager
import `in`.saath.voice.backend.BackendState
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.data.remote.SpeechApi
import `in`.saath.voice.language.LanguageManager
import java.io.File
import java.util.Base64
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.*
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import retrofit2.HttpException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SpeechProviderManagerTest {
    private val app: Context = ApplicationProvider.getApplicationContext()

    @Test fun localRecognitionUsesNoMicrophoneWrapperAndSkipsUnchangedLanguageWrites() {
        val config = spy(SpeechConfiguration(app))
        val languages = mock(LanguageManager::class.java)
        `when`(languages.currentCode).thenReturn("hi")
        val client = BackendClient(config)
        val bridge = BackendConnectionManager(client, config)
        val provider = SpeechProviderManager.recognition(app, languages, bridge, config)
        mockConstruction(AudioRecorder::class.java).use { construction ->
            repeat(2) {
                provider.startListening(mock(SpeechResultListener::class.java))
                provider.stop()
            }
            verify(config, never()).setLanguageCode(anyString())
            `when`(languages.currentCode).thenReturn("bn")
            repeat(2) {
                provider.startListening(mock(SpeechResultListener::class.java))
                provider.stop()
            }
            verify(config, times(1)).setLanguageCode("bn")
            assertEquals("bn-IN", config.languageCode)
            assertTrue(construction.constructed().isEmpty())
        }
    }

    @Test fun replacementSessionCannotReceiveAPromptFromPreviousGeneration() {
        val api = mock(SpeechApi::class.java)
        val client = BackendClient(SpeechConfiguration(app))
        client.useSession(BackendClient.Session(api, "synthetic"))
        try {
            val result = client.textToSpeechBulbul("test", "hi-IN", "priya", 1.0, "wav", 1_000) { false }
            assertThrows(CancellationException::class.java) { result.get(5, TimeUnit.SECONDS) }
            verifyNoInteractions(api)
        } finally {
            client.useSession(null)
        }
    }

    @Test fun bothSpeechPathsRejectEmptyOrErroredResponsesWithoutLoggingPrivateValues() {
        ShadowLog.setLoggable("DevelopmentDiagnostics", Log.DEBUG)
        val client = BackendClient(SpeechConfiguration(app))
        val file = inputClip(app)
        try {
            val cases = listOf(
                204 to SpeechFailure.INVALID_RESPONSE,
                402 to SpeechFailure.CREDITS,
                403 to SpeechFailure.ACCESS,
                429 to SpeechFailure.LOCAL_LIMIT,
                504 to SpeechFailure.TIMEOUT
            )
            for ((status, expected) in cases) {
                val api = mock(SpeechApi::class.java) { call ->
                    if (call.method.name !in listOf("transcribe", "synthesize")) {
                        RETURNS_DEFAULTS.answer(call)
                    } else if (status == 204) null
                    else {
                        val body = """{"error":{"code":"LOCAL_RATE_LIMITED","message":"PRIVATE_MESSAGE"}}"""
                        throw HttpException(retrofit2.Response.error<String>(status, body.toResponseBody()))
                    }
                }
                client.useSession(BackendClient.Session(api, "PRIVATE_SESSION"))
                val results = listOf(
                    client.speechToTextMultipart(file, "hi-IN", "saaras:v4", "transcribe"),
                    client.textToSpeechBulbul("PRIVATE_PROMPT", "bn-IN", "priya", 1.0, "wav", 3_000)
                )
                for (result in results) {
                    val problem = assertThrows(ExecutionException::class.java) { result.get(5, TimeUnit.SECONDS) }
                    assertEquals(expected, SpeechFailure.from(problem))
                    assertEquals(expected.name, problem.cause?.message)
                }
                assertEquals(
                    listOf("synthesize", "transcribe"),
                    mockingDetails(api).invocations.map { it.method.name }.sorted()
                )
            }
            val logs = ShadowLog.getLogsForTag("DevelopmentDiagnostics")
            assertEquals(cases.size * 2, logs.count { it.msg.contains("outcome=FAILED") })
            assertTrue(ShadowLog.getLogs().none { it.msg?.contains("PRIVATE_") == true })
        } finally {
            SpeechAudio.discard(file)
            client.useSession(null)
        }
    }

    @Test fun switchedSessionInvalidatesAnAlreadyRenderedPromptUntilStopped() {
        val config = SpeechConfiguration(app)
        val client = BackendClient(config)
        val api = mock(SpeechApi::class.java) { call ->
            if (call.method.name == "synthesize") {
                JsonObject().apply {
                    add("audios", JsonArray().apply { add(Base64.getEncoder().encodeToString(silentWav())) })
                }
            } else RETURNS_DEFAULTS.answer(call)
        }
        client.useSession(BackendClient.Session(api, "synthetic"))
        val bridge = mock(BackendConnectionManager::class.java)
        val state = MutableStateFlow(BackendState(connected = true, provider = "saaras", generation = 1))
        `when`(bridge.state).thenReturn(state)
        `when`(bridge.client).thenReturn(client)
        val provider = SpeechProviderManager.synthesis(app, LanguageManager(app, config), bridge, config)
        val output = CompletableFuture<File>()
        try {
            provider.synthesize("test", object : SpeechResultListener {
                override fun onResult(result: String) { output.complete(File(result)) }
                override fun onError(error: String) { output.completeExceptionally(AssertionError(error)) }
            })
            val audio = output.get(5, TimeUnit.SECONDS)
            assertArrayEquals(silentWav(), audio.readBytes())
            assertTrue(provider.isAvailable)
            state.value = state.value.copy(generation = 2)
            assertFalse(provider.isAvailable)
            provider.stop()
            assertTrue(provider.isAvailable)
        } finally {
            provider.stop()
            client.useSession(null)
            output.thenAccept(SpeechAudio::discard)
        }
    }
}
