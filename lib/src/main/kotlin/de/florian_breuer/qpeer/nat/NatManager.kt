package de.florian_breuer.qpeer.nat

import de.florian_breuer.qpeer.util.Logger
import io.libp2p.core.Connection
import io.libp2p.core.Host
import io.libp2p.core.multiformats.Multiaddr
import kotlinx.coroutines.*

/**
 * Manages NAT traversal using only libp2p features:
 * 1. Try direct connection to known addresses
 * 2. Fall back to circuit relay (libp2p relay v2)
 *
 * External address discovery relies on the libp2p Identify protocol
 * (peers report our observed address).
 */
internal class NatManager(
    private val scope: CoroutineScope,
) {

    data class ConnectionResult(val addr: String, val connection: Connection)

    /**
     * Attempt to connect to a peer, trying direct dial first,
     * then circuit relay if direct fails.
     *
     * @return The connection and the multiaddr that succeeded, or null if all methods failed
     */
    suspend fun connectWithFallback(
        host: Host,
        directAddrs: List<String>,
        relayAddr: String? = null,
        targetPeerId: String? = null,
        directTimeoutMs: Long = 10_000L,
    ): ConnectionResult? = withContext(Dispatchers.IO) {
        // Try direct addresses first
        for (addr in directAddrs) {
            try {
                Logger.d("Attempting direct connection: $addr")
                val conn = withTimeout(directTimeoutMs) {
                    host.network.connect(Multiaddr(addr)).get()
                }
                Logger.i("Direct connection succeeded: $addr")
                return@withContext ConnectionResult(addr, conn)
            } catch (e: Exception) {
                Logger.d("Direct connection failed: $addr — ${e.message}")
            }
        }

        // Try circuit relay if available
        if (relayAddr != null && targetPeerId != null) {
            try {
                val relayMultiaddr = "$relayAddr/p2p-circuit/p2p/$targetPeerId"
                Logger.d("Attempting relay connection: $relayMultiaddr")
                val conn = withTimeout(15_000L) {
                    host.network.connect(Multiaddr(relayMultiaddr)).get()
                }
                Logger.i("Relay connection succeeded via: $relayMultiaddr")
                return@withContext ConnectionResult(relayMultiaddr, conn)
            } catch (e: Exception) {
                Logger.w("Relay connection failed", e)
            }
        }

        Logger.w("All connection methods failed")
        null
    }
}
