package de.florian_breuer.qpeer.discovery

import android.content.Context
import de.florian_breuer.qpeer.auth.PeerAllowlist
import de.florian_breuer.qpeer.util.Logger
import io.libp2p.core.Host
import io.libp2p.core.multiformats.Multiaddr
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/**
 * Orchestrates all peer discovery methods in priority order:
 * 1. mDNS (LAN, fastest)
 * 2. Direct dial last-known address
 * 3. Bootstrap / DHT
 * 4. Circuit relay fallback
 */
internal class DiscoveryManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val allowlist: PeerAllowlist,
) {

    data class DiscoveredPeer(
        val peerId: String,
        val multiaddr: String,
        val source: DiscoverySource,
    )

    enum class DiscoverySource { MDNS, DIRECT_DIAL, BOOTSTRAP, RELAY }

    private val mdns = MdnsDiscovery(context)
    private val bootstrap = BootstrapConnector()

    private val _discoveredPeers = MutableSharedFlow<DiscoveredPeer>(extraBufferCapacity = 32)
    val discoveredPeers: SharedFlow<DiscoveredPeer> = _discoveredPeers.asSharedFlow()

    private var discoveryJob: Job? = null

    /**
     * Start all discovery mechanisms.
     *
     * @param host The running libp2p host
     * @param bootstrapAddrs Bootstrap node multiaddrs
     * @param lastKnownAddrs Last-known multiaddrs for known peers
     * @param targetPeerId Optional specific peer to find
     */
    fun start(
        host: Host,
        bootstrapAddrs: List<String> = emptyList(),
        lastKnownAddrs: Map<String, List<String>> = emptyMap(),
        targetPeerId: String? = null,
    ) {
        stop()

        // Start libp2p native mDNS
        mdns.start(host)

        // Forward mDNS discoveries (filtered by allowlist)
        discoveryJob = scope.launch {
            // mDNS listener
            launch {
                mdns.discoveredPeers.collect { peer ->
                    if (allowlist.isEmpty || allowlist.isAllowed(peer.peerId)) {
                        _discoveredPeers.emit(
                            DiscoveredPeer(peer.peerId, peer.multiaddr, DiscoverySource.MDNS)
                        )
                    } else {
                        Logger.d("mDNS discovered peer not in allowlist: ${peer.peerId}")
                    }
                }
            }

            // Try direct dial to last-known addresses (after 5s mDNS timeout)
            if (lastKnownAddrs.isNotEmpty()) {
                launch {
                    delay(5_000L) // Give mDNS 5 seconds first
                    lastKnownAddrs.forEach { (peerId, addrs) ->
                        if (targetPeerId != null && peerId != targetPeerId) return@forEach
                        for (addr in addrs) {
                            try {
                                Logger.d("Trying direct dial to $peerId at $addr")
                                withTimeout(10_000L) {
                                    host.network.connect(Multiaddr(addr)).get()
                                }
                                _discoveredPeers.emit(
                                    DiscoveredPeer(peerId, addr, DiscoverySource.DIRECT_DIAL)
                                )
                                return@launch // found it
                            } catch (e: Exception) {
                                Logger.d("Direct dial failed for $addr: ${e.message}")
                            }
                        }
                    }
                }
            }

            // Bootstrap connection (parallel with mDNS, after 5s)
            if (bootstrapAddrs.isNotEmpty()) {
                launch {
                    delay(5_000L) // Give mDNS priority
                    val result = bootstrap.connect(host, bootstrapAddrs)
                    if (result.connected.isEmpty() && result.failed.isNotEmpty()) {
                        Logger.w("All bootstrap nodes unreachable")
                    }
                }
            }
        }
    }

    fun stop() {
        discoveryJob?.cancel()
        discoveryJob = null
        mdns.stop()
    }

    /**
     * Perform a targeted search for a specific peer.
     * Tries all discovery methods with increasing timeouts.
     */
    suspend fun findPeer(
        host: Host,
        targetPeerId: String,
        bootstrapAddrs: List<String> = emptyList(),
        lastKnownAddrs: List<String> = emptyList(),
        timeoutMs: Long = 30_000L,
    ): DiscoveredPeer? = withContext(Dispatchers.IO) {
        val result = CompletableDeferred<DiscoveredPeer?>()

        // Start discovery
        start(
            host = host,
            bootstrapAddrs = bootstrapAddrs,
            lastKnownAddrs = if (lastKnownAddrs.isNotEmpty()) mapOf(targetPeerId to lastKnownAddrs) else emptyMap(),
            targetPeerId = targetPeerId,
        )

        // Wait for the target peer to appear
        val collectJob = scope.launch {
            discoveredPeers
                .filter { it.peerId == targetPeerId }
                .first()
                .let { result.complete(it) }
        }

        try {
            withTimeout(timeoutMs) {
                result.await()
            }
        } catch (e: TimeoutCancellationException) {
            Logger.w("Peer discovery timed out for $targetPeerId")
            null
        } finally {
            collectJob.cancel()
        }
    }
}
