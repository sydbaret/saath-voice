package `in`.saath.voice.backend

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
}

/** All state transitions run on main. A previous session can never end a more recent one. */
class BackendConnectionManager(
    internal val client: BackendClient,
    private val config: SpeechConfiguration
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val current = MutableStateFlow(BackendState())
    val state = current.asStateFlow()
    private var pairing: Job? = null
    private var monitor: Job? = null
    private var foreground = false
    private var remembered: ByteArray? = null

    init {
        client.onExpired = { session ->
            scope.launch { if (client.current === session) end(BridgeIssue.EXPIRED, forget = true) }
        }
    }

    fun connect(certificate: ByteArray, code: String) {
        if (current.value.connecting || current.value.connected) return
        val cert = if (certificate.isEmpty()) remembered ?: certificate else certificate.copyOf()
        val number = current.value.generation + 1
        current.value = BackendState(connecting = true, generation = number)
        pairing = scope.launch {
            try {
                val session = withContext(Dispatchers.IO) { client.pair(cert, code) }
                if (current.value.generation != number) return@launch
                remembered = cert
                client.useSession(session)
                config.recognitionProvider = "saaras"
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
                    if (status["active"]?.asBoolean != true) throw IOException()
                    delay(60_000)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (client.current === session) end(BridgeIssue.EXPIRED, forget = true)
            }
        }
    }

    fun disconnect() = end(null, forget = false)
    fun unpair() = end(null, forget = true)

    private fun end(issue: BridgeIssue?, forget: Boolean) {
        pairing?.cancel()
        monitor?.cancel()
        val session = client.current
        client.useSession(null)
        if (forget) remembered = null
        config.recognitionProvider = "android"
        current.value = BackendState(paired = remembered != null, issue = issue,
            generation = current.value.generation + 1)
        // Always clear local access first. The server enforces an independent hard expiry.
        if (session != null && issue != BridgeIssue.EXPIRED) scope.launch(Dispatchers.IO) {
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
