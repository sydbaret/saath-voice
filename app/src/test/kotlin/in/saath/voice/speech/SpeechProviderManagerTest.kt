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
import org.junit.Before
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

    @Before
    fun clearPrefs() {
        val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("speech_config", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
    }

    @Test fun storedCallDefaultsMigrateWithoutReplacingCustomizedVocabulary() {
        val config = SpeechConfiguration(app)
        val preferences = app.getSharedPreferences("speech_config", Context.MODE_PRIVATE)
        preferences.edit()
            .putStringSet("voice_call_keywords", setOf("কল", "voice call", "वॉइस कॉल", "ভয়েস কল"))
            .putString("call_keywords", "call,कॉल")
            .putString("video_call_keywords", "ভিডিও কল,video call,वीडियो कॉल")
            .apply()
        assertTrue("কল" in config.callKeywords)
        assertFalse("কল" in config.voiceCallKeywords)
        assertTrue(config.voiceCallKeywords.containsAll(listOf("voice", "অডিও", "वॉयस")))
        assertTrue(config.videoCallKeywords.containsAll(listOf("video", "ভিডিও", "वीडियो")))
        preferences.edit()
            .putStringSet("voice_call_keywords", setOf("custom"))
            .putString("call_keywords", "")
            .putStringSet("video_call_keywords", emptySet())
            .apply()
        assertEquals(setOf("custom"), config.voiceCallKeywords)
        assertTrue(config.callKeywords.isEmpty())
        assertTrue(config.videoCallKeywords.isEmpty())
    }

    @Test fun restartWithSarvamSelectedBlocksBothSpeechPathsUntilAnExplicitChoice() {
        val config = SpeechConfiguration(app)
        config.recognitionProvider = "saaras"
        val client = BackendClient(config)
        val bridge = BackendConnectionManager(client, config)
        val languages = LanguageManager(app, config)
        val recognizer = SpeechProviderManager.recognition(app, languages, bridge, config)
        val synthesis = SpeechProviderManager.synthesis(app, languages, bridge, config)
        val listener = mock(SpeechResultListener::class.java)
        assertFalse(bridge.state.value.speechReady)
        assertFalse(recognizer.isAvailable)
        assertFalse(synthesis.isAvailable)
        assertEquals("saaras", recognizer.providerName)
        assertEquals("bulbul", synthesis.providerName)
        mockConstruction(AndroidSpeechRecognizer::class.java).use { android ->
            mockConstruction(AndroidSpeechSynthesizer::class.java).use { tts ->
                recognizer.startListening(listener)
                synthesis.synthesize("test", listener)
                verify(listener, times(2)).onFailure(SpeechFailure.DISCONNECTED)
                assertTrue(android.constructed().isEmpty())
                assertTrue(tts.constructed().isEmpty())
            }
        }
        bridge.disconnect()
        assertTrue(bridge.state.value.speechReady)
        assertEquals("android", recognizer.providerName)
        assertEquals("android", synthesis.providerName)
        assertEquals("android", config.recognitionProvider)
    }

    @Test fun simultaneousListenersAndProviderLossReleaseExactlyOneRecorderPerTurn() {
        val config = SpeechConfiguration(app)
        val bridge = mock(BackendConnectionManager::class.java)
        val running = BackendState(connected = true, provider = "saaras", generation = 1)
        val state = MutableStateFlow(running)
        `when`(bridge.state).thenReturn(state)
        `when`(bridge.client).thenReturn(BackendClient(config))
        fun recognizer() = SpeechProviderManager.recognition(app, LanguageManager(app, config), bridge, config)
        val first = recognizer()
        val second = recognizer()
        mockConstruction(AudioRecorder::class.java).use { captures ->
            try {
                repeat(10) { index ->
                    state.value = running.copy(generation = 2L * index + 1)
                    val listening = mock(SpeechResultListener::class.java)
                    val contender = mock(SpeechResultListener::class.java)
                    first.startListening(listening)
                    second.startListening(contender)
                    verify(contender).onFailure(SpeechFailure.BUSY)
                    assertEquals(index + 1, captures.constructed().size)
                    val capture = captures.constructed().last()
                    verify(capture).start()
                    val callback = mockingDetails(capture).invocations.single { it.method.name == "setCallback" }
                        .getArgument<AudioRecorder.Callback>(0)
                    callback.onInputLevel(.75f)
                    verify(listening).onInputLevel(.75f)
                    state.value = BackendState(provider = "saaras", generation = 2L * index + 2)
                    callback.onInputLevel(.9f)
                    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                    first.stop()
                    second.stop()
                    callback.onInputLevel(.3f)
                    verify(capture).cancel()
                    verify(listening).onFailure(SpeechFailure.DISCONNECTED)
                    verifyNoMoreInteractions(listening, contender)
                }
            } finally {
                first.stop()
                second.stop()
            }
        }
    }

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

    @Test fun replacementSessionCannotReceiveAPromptOrRecordingFromPreviousGeneration() {
        val api = mock(SpeechApi::class.java)
        val client = BackendClient(SpeechConfiguration(app))
        client.useSession(BackendClient.Session(api, "synthetic"))
        val recording = inputClip(app)
        try {
            val result = client.textToSpeechBulbul("test", "hi-IN", "priya", 1.0, "wav", 1_000) { false }
            assertThrows(CancellationException::class.java) { result.get(5, TimeUnit.SECONDS) }
            val transcript = client.speechToTextMultipart(recording, "hi-IN", "saaras:v4", "transcribe") { false }
            assertThrows(CancellationException::class.java) { transcript.get(5, TimeUnit.SECONDS) }
            verifyNoInteractions(api)
        } finally {
            SpeechAudio.discard(recording)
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
                    add("audios", JsonArray().apply { add(Base64.getEncoder().encodeToString(promptWav())) })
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
            assertArrayEquals(promptWav(), audio.readBytes())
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
