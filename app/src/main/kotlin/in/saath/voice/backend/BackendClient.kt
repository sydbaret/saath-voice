package `in`.saath.voice.backend

import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.data.remote.SpeechApi
import `in`.saath.voice.diagnostics.DevelopmentDiagnostics
import `in`.saath.voice.diagnostics.DevelopmentDiagnostics.Provider
import `in`.saath.voice.diagnostics.DevelopmentDiagnostics.Outcome
import `in`.saath.voice.speech.SpeechException
import `in`.saath.voice.speech.SpeechFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import java.io.File
import java.io.IOException
import java.net.Proxy
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import okhttp3.CertificatePinner
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.function.BooleanSupplier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.future.future
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class BackendClient(private val config: SpeechConfiguration) {
    internal class Session(val api: SpeechApi, val token: String) {
        val requests = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    @Volatile internal var current: Session? = null
        private set
    internal var onSessionLost: (Session, BridgeIssue) -> Unit = { _, _ -> }

    // The user selects the public certificate supplied over authorized USB.
    // Trust exactly that key, only for loopback. Keep normal hostname validation.
    private fun transport(pem: ByteArray): SpeechApi {
        val url = config.baseUrl.toHttpUrl()
        require(url.isHttps && url.host == "127.0.0.1" && url.encodedPath == "/" &&
            url.username.isEmpty() && url.password.isEmpty() && url.query == null && url.fragment == null)
        require(pem.size in 1..8192)
        val certificate = CertificateFactory.getInstance("X.509")
            .generateCertificate(pem.inputStream()) as X509Certificate
        certificate.checkValidity()
        val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setCertificateEntry("saath-bridge", certificate)
        }
        val manager = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            .apply { init(store) }.trustManagers.filterIsInstance<X509TrustManager>().single()
        val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(manager), null) }
        val http = OkHttpClient.Builder()
            .sslSocketFactory(tls.socketFactory, manager)
            .certificatePinner(CertificatePinner.Builder().add(url.host, CertificatePinner.pin(certificate)).build())
            .proxy(Proxy.NO_PROXY)
            .followRedirects(false)
            .retryOnConnectionFailure(false)
            // OkHttp can follow a 503 Retry-After: 0 independently of connection retries.
            // Neither chargeable speech POSTs nor a pairing code may be replayed.
            .addInterceptor { chain ->
                val request = chain.request()
                val body = request.body ?: return@addInterceptor chain.proceed(request)
                val once = object : RequestBody() {
                    override fun isOneShot() = true
                    override fun contentType() = body.contentType()
                    override fun contentLength() = body.contentLength()
                    override fun writeTo(sink: BufferedSink) = body.writeTo(sink)
                }
                chain.proceed(request.newBuilder().method(request.method, once).build())
            }
            .addInterceptor(SpeechResponseLimit())
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(config.timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .callTimeout(config.timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .build()
        return Retrofit.Builder().baseUrl(url).client(http)
            .addConverterFactory(BridgeResponseConverter)
            .addConverterFactory(GsonConverterFactory.create())
            .build().create(SpeechApi::class.java)
    }

    internal suspend fun pair(certificate: ByteArray, code: String): Session {
        val api = transport(certificate)
        val health = api.health()
        val version = health["protocol"]
        if (health.has("error") || health["status"] != JsonPrimitive("ok") ||
            version !is JsonPrimitive || !version.isNumber || version.asString != "2"
        ) {
            throw PairingFailure(BridgeIssue.INCOMPATIBLE)
        }
        if (health["speechAvailable"] != JsonPrimitive(true)) throw PairingFailure(BridgeIssue.UNCONFIGURED)
        if (!code.matches(Regex("[0-9]{8}"))) throw PairingFailure(BridgeIssue.CODE)
        val pairing = api.pair(code)
        val token = pairing["credential"]
        if (pairing.has("error") || token !is JsonPrimitive || !token.isString ||
            token.asString.isEmpty() || token.asString.any { it !in '!'..'~' }
        ) {
            throw PairingFailure(BridgeIssue.INCOMPATIBLE)
        }
        return Session(api, token.asString)
    }

    internal fun useSession(value: Session?) {
        val old = current
        current = value
        if (old !== value) old?.requests?.cancel()
    }

    private fun <T> request(
        provider: Provider, model: String, language: String, block: suspend Session.() -> T
    ): CompletableFuture<T> {
        val owner = current ?: return CompletableFuture<T>().apply {
            completeExceptionally(SpeechException(SpeechFailure.DISCONNECTED))
        }
        return owner.requests.future {
            if (current !== owner) throw CancellationException("Expired session")
            val start = System.nanoTime()
            var status = 0
            var outcome = Outcome.FAILED
            try {
                owner.block().also {
                    status = 200
                    outcome = Outcome.SUCCESS
                }
            } catch (failure: HttpException) {
                status = failure.code()
                if (status == 401) onSessionLost(owner, BridgeIssue.EXPIRED)
                throw SpeechException(failure.speechFailure())
            } catch (_: TimeoutCancellationException) {
                throw SpeechException(SpeechFailure.TIMEOUT)
            } catch (failure: CancellationException) {
                outcome = Outcome.CANCELLED
                throw failure
            } catch (_: com.google.gson.JsonParseException) {
                throw SpeechException(SpeechFailure.INVALID_RESPONSE)
            } catch (_: com.google.gson.stream.MalformedJsonException) {
                throw SpeechException(SpeechFailure.INVALID_RESPONSE)
            } catch (_: java.nio.charset.CharacterCodingException) {
                throw SpeechException(SpeechFailure.INVALID_RESPONSE)
            } catch (_: java.io.EOFException) {
                throw SpeechException(SpeechFailure.INVALID_RESPONSE)
            } catch (failure: IOException) {
                ensureActive()
                // A lost local transport invalidates the session now. HTTP provider errors,
                // bad payloads, evicted files and individual request timeouts do not.
                if (failure !is SpeechException && failure !is java.io.FileNotFoundException &&
                    failure !is java.io.InterruptedIOException
                ) onSessionLost(owner, BridgeIssue.UNREACHABLE)
                throw SpeechException(SpeechFailure.from(failure))
            } finally {
                val duration = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)
                DevelopmentDiagnostics.record(provider, model, language, status, duration, outcome)
            }
        }
    }

    // The Java providers cancel their futures on stop. Cancellation propagates to Retrofit.
    @JvmOverloads
    fun speechToTextMultipart(
        file: File, language: String, model: String, mode: String,
        sessionCurrent: BooleanSupplier = BooleanSupplier { true }
    ): CompletableFuture<String> = request(Provider.SAARAS, model, language) {
        validateRecording(file)
        if (!sessionCurrent.asBoolean) throw CancellationException("Expired recording")
        val text = "text/plain".toMediaType()
        val part = MultipartBody.Part.createFormData(
            "file", "speech.wav", file.asRequestBody("audio/wav".toMediaType())
        )
        val response = api.transcribe(token, language.toRequestBody(text),
            model.toRequestBody(text), mode.toRequestBody(text), part)
            ?: throw SpeechException(SpeechFailure.INVALID_RESPONSE)
        val transcript = response["transcript"]
        if (response.has("error") || transcript == null || !transcript.isJsonPrimitive ||
            !transcript.asJsonPrimitive.isString
        ) {
            throw SpeechException(SpeechFailure.INVALID_RESPONSE)
        }
        if (transcript.asString.isBlank()) throw SpeechException(SpeechFailure.NO_SPEECH)
        response.toString()
    }

    @JvmOverloads
    fun textToSpeechBulbul(
        text: String, language: String, speaker: String, pace: Double, format: String, timeoutMs: Int,
        sessionCurrent: BooleanSupplier = BooleanSupplier { true }
    ): CompletableFuture<ByteArray> = request(Provider.BULBUL, config.bulbulModel, language) {
        // The worker may resume after a reconnect. Verify the original generation after
        // request() has pinned the session and before transferring the prompt.
        if (!sessionCurrent.asBoolean) throw CancellationException("Expired prompt")
        val body = JsonObject().apply {
            addProperty("text", text)
            addProperty("model", config.bulbulModel)
            addProperty("target_language_code", language)
            addProperty("speaker", speaker)
            addProperty("pace", pace)
            addProperty("output_audio_codec", format)
        }
        val response = withTimeout(timeoutMs.toLong()) { api.synthesize(token, body) }
            ?: throw SpeechException(SpeechFailure.INVALID_RESPONSE)
        val audio = response["audios"]?.takeIf { it.isJsonArray }?.asJsonArray?.singleOrNull()
        if (response.has("error") || audio == null || !audio.isJsonPrimitive || !audio.asJsonPrimitive.isString) {
            throw SpeechException(SpeechFailure.INVALID_RESPONSE)
        }
        decodePrompt(audio.asString)
    }
}
