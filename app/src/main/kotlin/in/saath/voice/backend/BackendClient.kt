package `in`.saath.voice.backend

import com.google.gson.JsonObject
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.data.remote.SpeechApi
import `in`.saath.voice.diagnostics.DevelopmentDiagnostics
import `in`.saath.voice.diagnostics.DevelopmentDiagnostics.Provider
import java.io.File
import java.io.IOException
import java.net.Proxy
import java.util.Base64
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.future.future
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class BackendClient(private val config: SpeechConfiguration) {
    private val requests = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val api by lazy {
        // adb reverse is a loopback route. Never let a redirect or system proxy forward
        // a pairing credential or a recording to an unrelated host.
        val url = config.baseUrl.toHttpUrl()
        require(url.host == "127.0.0.1" && url.encodedPath == "/")
        val http = OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .followRedirects(false)
            .retryOnConnectionFailure(false)
            .connectTimeout(3, TimeUnit.SECONDS)
            .callTimeout(config.timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .build()
        Retrofit.Builder().baseUrl(url).client(http)
            .addConverterFactory(GsonConverterFactory.create())
            .build().create(SpeechApi::class.java)
    }

    @Volatile private var credential: String? = null

    internal suspend fun checkHealth() {
        val result = api.health()
        if (result["status"]?.asString != "ok" || result["speechAvailable"]?.asBoolean != true) {
            throw IOException("Speech bridge unavailable")
        }
    }

    internal suspend fun pair(): String {
        checkHealth()
        return api.pair()["credential"]?.asString?.takeIf(String::isNotBlank)
            ?: throw IOException("Invalid pairing response")
    }

    internal fun useSession(value: String?) {
        credential = value
        if (value == null) requests.coroutineContext.cancelChildren()
    }

    private fun session() = credential ?: throw IOException("Speech bridge disconnected")

    private fun <T> request(
        provider: Provider, model: String, language: String, block: suspend () -> T
    ): CompletableFuture<T> = requests.future {
        val start = System.nanoTime()
        var status = 0
        try {
            block().also { status = 200 }
        } catch (failure: HttpException) {
            status = failure.code()
            throw failure
        } finally {
            val duration = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)
            DevelopmentDiagnostics.record(provider, model, language, status, duration, status == 200)
        }
    }

    // The Java providers cancel their futures on stop. Cancellation propagates to Retrofit.
    fun speechToTextMultipart(
        file: File, language: String, model: String, mode: String
    ): CompletableFuture<String> = request(Provider.SAARAS, model, language) {
        val text = "text/plain".toMediaType()
        val part = MultipartBody.Part.createFormData(
            "file", "speech.wav", file.asRequestBody("audio/wav".toMediaType())
        )
        val response = api.transcribe(session(), language.toRequestBody(text),
            model.toRequestBody(text), mode.toRequestBody(text), part)
        val transcript = response["transcript"]
        if (response.has("error") || transcript == null || !transcript.isJsonPrimitive ||
            !transcript.asJsonPrimitive.isString
        ) {
            throw IOException("Missing transcript")
        }
        response.toString()
    }

    fun textToSpeechBulbul(
        text: String, language: String, speaker: String, pace: Double, format: String, timeoutMs: Int
    ): CompletableFuture<ByteArray> = request(Provider.BULBUL, config.bulbulModel, language) {
        val body = JsonObject().apply {
            addProperty("text", text)
            addProperty("model", config.bulbulModel)
            addProperty("target_language_code", language)
            addProperty("speaker", speaker)
            addProperty("pace", pace)
            addProperty("output_audio_codec", format)
        }
        val response = withTimeout(timeoutMs.toLong()) { api.synthesize(session(), body) }
        val audio = response.getAsJsonArray("audios")?.firstOrNull()?.asString
            ?.takeIf(String::isNotBlank) ?: throw IOException("Missing synthesized audio")
        Base64.getDecoder().decode(audio)
    }
}
