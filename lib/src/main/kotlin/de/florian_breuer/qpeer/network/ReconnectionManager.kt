package de.florian_breuer.qpeer.network

import de.florian_breuer.qpeer.util.Logger
import kotlinx.coroutines.*

/**
 * Handles automatic reconnection with exponential backoff.
 */
internal class ReconnectionManager(
    private val scope: CoroutineScope,
    private val initialDelayMs: Long = 5_000L,
    private val maxDelayMs: Long = 60_000L,
) {

    private var reconnectJob: Job? = null
    private var attempts = 0

    var onReconnectAttempt: (suspend (attempt: Int) -> Boolean)? = null

    fun startReconnecting() {
        if (reconnectJob?.isActive == true) return
        attempts = 0

        reconnectJob = scope.launch {
            while (isActive) {
                attempts++
                val delay = (initialDelayMs * (1L shl (attempts - 1).coerceAtMost(6)))
                    .coerceAtMost(maxDelayMs)

                Logger.i("Reconnection attempt $attempts in ${delay}ms")
                delay(delay)

                try {
                    val success = onReconnectAttempt?.invoke(attempts) ?: false
                    if (success) {
                        Logger.i("Reconnection successful on attempt $attempts")
                        attempts = 0
                        return@launch
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Logger.w("Reconnection attempt $attempts failed", e)
                }
            }
        }
    }

    fun stopReconnecting() {
        reconnectJob?.cancel()
        reconnectJob = null
        attempts = 0
    }

    fun reset() {
        attempts = 0
    }
}
