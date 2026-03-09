package de.florian_breuer.qpeer

/**
 * Configuration for a QPeer node.
 *
 * ```kotlin
 * val config = QPeerConfig(
 *     bootstrapNodes = listOf("/ip4/1.2.3.4/tcp/4001/p2p/12D3KooW..."),
 *     enableMdns = true,
 * )
 * ```
 */
data class QPeerConfig(
    /** TCP port to listen on. 0 = random available port. */
    val listenPort: Int = 0,

    /** IP address to bind to. */
    val listenAddress: String = "0.0.0.0",

    /** Bootstrap node multiaddrs for DHT entry. */
    val bootstrapNodes: List<String> = DEFAULT_BOOTSTRAP_NODES,

    /** Circuit relay node multiaddr. */
    val relayNode: String? = null,

    /** Enable mDNS local network discovery. */
    val enableMdns: Boolean = true,

    /** Reconnection interval in milliseconds. */
    val reconnectIntervalMs: Long = 5_000L,

    /** Maximum reconnection attempts. */
    val maxReconnectAttempts: Int = 10,

    /** Enable debug logging. */
    val debugLogging: Boolean = false,
) {
    companion object {
        /** Hardcoded bootstrap nodes that are always available. */
        val DEFAULT_BOOTSTRAP_NODES: List<String> = listOf(
            "/dns4/bootstrap.qpeer.florian-breuer.de/tcp/4001",
        )
    }
}
