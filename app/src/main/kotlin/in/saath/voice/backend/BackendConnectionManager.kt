package `in`.saath.voice.backend

import `in`.saath.voice.config.SpeechConfiguration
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

data class BackendState(
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val provider: String = "android",
    val failed: Boolean = false,
    val paired: Boolean = false
)

/** Only an explicit user action starts pairing. A credential is valid for this process only. */
class BackendConnectionManager(
    internal val client: BackendClient,
    private val config: SpeechConfiguration
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val current = MutableStateFlow(BackendState())
    val state = current.asStateFlow()
    private var monitor: Job? = null

    fun connect() {
        if (monitor?.isActive == true) return
        current.value = BackendState(connecting = true, paired = current.value.paired)
        monitor = scope.launch {
            try {
                client.useSession(withContext(Dispatchers.IO) { client.pair() })
                config.recognitionProvider = "saaras"
                current.value = BackendState(connected = true, provider = "saaras", paired = true)
                while (isActive) {
                    delay(30_000)
                    withContext(Dispatchers.IO) { client.checkHealth() }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed()
            }
        }
    }

    fun disconnect() {
        monitor?.cancel()
        client.useSession(null)
        config.recognitionProvider = "android"
        current.value = BackendState(paired = current.value.paired)
    }

    fun unpair() {
        disconnect()
        current.value = BackendState()
    }

    private fun failed() {
        unpair()
        current.value = BackendState(failed = true)
    }
}
