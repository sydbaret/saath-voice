package `in`.saath.voice.backend

import com.google.gson.JsonPrimitive
import `in`.saath.voice.config.SpeechConfiguration
import java.io.IOException
import java.security.GeneralSecurityException
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.HttpException

enum class BridgeIssue { UNREACHABLE, INCOMPATIBLE, UNCONFIGURED, CERTIFICATE, CODE, EXPIRED }

internal class PairingFailure(val issue: BridgeIssue) : IOException()

data class BackendState(
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val provider: String = "android",
    val paired: Boolean = false,
    val issue: BridgeIssue? = null,
    val generation: Long = 0
) {
    val failed get() = issue != null
    val speechReady get() = !connecting && when (provider) {
        "android" -> !connected
        "saaras" -> connected
        else -> false
    }
}

/** All state transitions run on main. A previous session can never end a more recent one. */
class BackendConnectionManager(
    internal val client: BackendClient,
    private val config: SpeechConfiguration
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    // A process restart loses the session credential, never the user's choice of provider.
    private val current = MutableStateFlow(
        if (config.recognitionProvider == "saaras") BackendState(provider = "saaras", issue = BridgeIssue.EXPIRED)
        else BackendState()
    )
    val state = current.asStateFlow()
    private var pairing: Job? = null
    private var monitor: Job? = null
    private var foreground = false
    private var remembered: ByteArray? = null

    init {
        client.onSessionLost = { session, issue ->
            scope.launch { if (client.current === session) end(issue, forget = true) }
        }
    }

    fun connect(certificate: ByteArray, code: String) {
        if (current.value.connecting || current.value.connected) return
        val cert = if (certificate.isEmpty()) remembered ?: certificate else certificate.copyOf()
        val number = current.value.generation + 1
        current.value = BackendState(connecting = true, generation = number, provider = current.value.provider)
        pairing = scope.launch {
            try {
                val session = withContext(Dispatchers.IO) { client.pair(cert, code) }
                if (current.value.generation != number) return@launch
                config.recognitionProvider = "saaras"
                withContext(Dispatchers.IO) { config.awaitProviderWrite() }
                if (current.value.generation != number) return@launch
                remembered = cert
                client.useSession(session)
                current.value = BackendState(connected = true, provider = "saaras", paired = true, generation = number)
                supervise(session, immediate = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (current.value.generation != number) return@launch
                val issue = when (e) {
                    is PairingFailure -> e.issue
                    is SSLException, is GeneralSecurityException, is IllegalArgumentException -> BridgeIssue.CERTIFICATE
                    is HttpException -> if (e.code() == 401) BridgeIssue.CODE else BridgeIssue.INCOMPATIBLE
                    else -> BridgeIssue.UNREACHABLE
                }
                end(issue, forget = true)
            }
        }
    }

    fun setForeground(active: Boolean) {
        if (active == foreground) return
        foreground = active
        monitor?.cancel()
        if (active) client.current?.let { supervise(it, immediate = true) }
    }

    private fun supervise(session: BackendClient.Session, immediate: Boolean) {
        if (!foreground) return
        monitor = scope.launch {
            try {
                if (!immediate) delay(60_000)
                while (isActive && client.current === session) {
                    val status = session.api.session(session.token)
                    if (status.has("error") || status["active"] != JsonPrimitive(true)) {
                        throw PairingFailure(BridgeIssue.EXPIRED)
                    }
                    delay(60_000)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val issue = if (e is PairingFailure || (e is HttpException && e.code() == 401)) {
                    BridgeIssue.EXPIRED
                } else BridgeIssue.UNREACHABLE
                if (client.current === session) end(issue, forget = true)
            }
        }
    }

    fun disconnect() { end(null, forget = false) }
    /** Local access ends immediately. The job covers persistence and the remote attempt. */
    fun unpair(): Job? = end(null, forget = true)

    private fun end(issue: BridgeIssue?, forget: Boolean): Job? {
        pairing?.cancel()
        monitor?.cancel()
        val session = client.current
        client.useSession(null)
        if (forget) remembered = null
        // Only an explicit Settings action changes speech providers. A failed reconnect
        // must leave a previously selected Sarvam session blocked as well.
        val provider = if (issue == null) "android" else current.value.provider
        if (issue == null) config.recognitionProvider = provider
        current.value = BackendState(provider = provider, paired = remembered != null, issue = issue,
            generation = current.value.generation + 1)
        // Always clear local access first. The server enforces an independent hard expiry.
        if (issue != null) return null
        return scope.launch(Dispatchers.IO) {
            try {
                config.awaitProviderWrite()
            } catch (_: IOException) {
                // A restart may still show the paused provider. Never retain access for that reason.
                android.util.Log.w("Saath", "Unable to persist speech preference")
            }
            if (session == null) return@launch
            try {
                session.api.revoke(session.token)
            } catch (_: IOException) {
                // Server unreachable. The token is never persisted or automatically retried.
            } catch (_: HttpException) {
                // A server restart or an expired session can already have revoked this token.
            }
        }
    }
}
