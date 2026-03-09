package de.florian_breuer.qpeer.discovery

import de.florian_breuer.qpeer.util.Logger
import io.libp2p.core.Host
import io.libp2p.core.multiformats.Multiaddr
import kotlinx.coroutines.*

/**
 * Connects to bootstrap nodes for DHT entry and relay discovery.
 *
 * Bootstrap nodes are long-running, publicly reachable libp2p nodes
 * specified in the QR pairing payload.
 */
internal class BootstrapConnector {

    data class BootstrapResult(
        val connected: List<String>,
        val failed: List<String>,
    )

    /**
     * Attempt to connect to the given bootstrap multiaddrs.
     * Returns immediately after first successful connection.
     */
    suspend fun connect(
        host: Host,
        bootstrapAddrs: List<String>,
        timeoutMs: Long = 30_000L,
    ): BootstrapResult = withContext(Dispatchers.IO) {
        val connected = mutableListOf<String>()
        val failed = mutableListOf<String>()

        if (bootstrapAddrs.isEmpty()) {
            Logger.d("No bootstrap addresses configured")
            return@withContext BootstrapResult(connected, failed)
        }

        Logger.i("Connecting to ${bootstrapAddrs.size} bootstrap node(s)...")

        val jobs = bootstrapAddrs.map { addr ->
            async {
                try {
                    withTimeout(timeoutMs) {
                        val multiaddr = Multiaddr(addr)
                        host.network.connect(multiaddr).get()
                        Logger.i("Connected to bootstrap: $addr")
                        synchronized(connected) { connected.add(addr) }
                    }
                } catch (e: Exception) {
                    Logger.w("Failed to connect to bootstrap: $addr", e)
                    synchronized(failed) { failed.add(addr) }
                }
            }
        }

        jobs.awaitAll()
        BootstrapResult(connected, failed)
    }
}
