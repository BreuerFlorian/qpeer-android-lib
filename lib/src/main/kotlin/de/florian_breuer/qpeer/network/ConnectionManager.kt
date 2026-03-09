package de.florian_breuer.qpeer.network

import de.florian_breuer.qpeer.api.PeerInfo
import de.florian_breuer.qpeer.auth.PeerAllowlist
import de.florian_breuer.qpeer.storage.PeerStore
import de.florian_breuer.qpeer.util.Logger
import io.libp2p.core.Connection
import io.libp2p.core.ConnectionHandler
import io.libp2p.core.Host
import io.libp2p.core.PeerId
import io.libp2p.core.multiformats.Multiaddr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Tracks active connections, handles peer connect/disconnect events,
 * and enforces the PeerID allowlist.
 */
internal class ConnectionManager(
    private val scope: CoroutineScope,
    private val allowlist: PeerAllowlist,
    private val peerStore: PeerStore,
) {

    private val _connectedPeers = MutableStateFlow<List<PeerInfo>>(emptyList())
    val connectedPeers: StateFlow<List<PeerInfo>> = _connectedPeers.asStateFlow()

    private val _peerConnected = MutableSharedFlow<PeerInfo>(extraBufferCapacity = 16)
    val peerConnected: SharedFlow<PeerInfo> = _peerConnected.asSharedFlow()

    private val _peerDisconnected = MutableSharedFlow<PeerInfo>(extraBufferCapacity = 16)
    val peerDisconnected: SharedFlow<PeerInfo> = _peerDisconnected.asSharedFlow()

    private val activeConnections = mutableMapOf<String, Connection>()
    private val pendingConnections = mutableMapOf<String, Connection>()

    /**
     * Called when a new peer connection is established.
     *
     * Does NOT auto-trust unknown peers. Authentication must happen via the
     * /qpeer/auth/1.0.0 protocol first. Only peers already in the allowlist
     * are accepted here. New peers must be added via [onPeerAuthenticated].
     */
    fun onPeerConnected(peerId: String, connection: Connection) {
        if (!allowlist.isAllowed(peerId)) {
            // Don't auto-trust — the auth protocol handler will add the peer
            // to the allowlist after successful HMAC challenge-response.
            Logger.i("Peer $peerId connected but not yet authenticated — awaiting auth protocol")
            // Keep the connection alive so the auth protocol can run on it
            pendingConnections[peerId] = connection
            connection.closeFuture().thenAccept {
                scope.launch {
                    if (pendingConnections[peerId] === connection) {
                        pendingConnections.remove(peerId)
                        Logger.i("Pending connection closed for $peerId")
                    }
                }
            }
            return
        }

        acceptConnection(peerId, connection)
    }

    /**
     * Called after the /qpeer/auth/1.0.0 protocol succeeds for a peer.
     * Adds the peer to the allowlist and promotes the pending connection.
     */
    fun onPeerAuthenticated(peerId: String) {
        allowlist.add(peerId)
        Logger.i("Peer authenticated and added to allowlist: $peerId")

        // Promote pending connection to active
        val connection = pendingConnections.remove(peerId)
        if (connection != null) {
            acceptConnection(peerId, connection)
        }
    }

    /**
     * Called when auth fails for a peer. Closes and removes the pending connection.
     */
    fun onPeerAuthFailed(peerId: String, reason: String) {
        Logger.w("Auth failed for $peerId: $reason")
        pendingConnections.remove(peerId)?.let { conn ->
            try {
                conn.close()
            } catch (e: Exception) {
                Logger.w("Error closing rejected connection", e)
            }
        }
    }

    private fun acceptConnection(peerId: String, connection: Connection) {
        activeConnections[peerId] = connection
        val remoteAddr = try {
            val addr = connection.remoteAddress().toString()
            if (addr.contains("/p2p/")) addr else "$addr/p2p/$peerId"
        } catch (_: Exception) { null }
        peerStore.addPeer(peerId, listOfNotNull(remoteAddr))
        updateConnectedPeers()

        // Auto-detect disconnection when the underlying connection closes
        connection.closeFuture().thenAccept {
            scope.launch {
                if (activeConnections[peerId] === connection) {
                    onPeerDisconnected(peerId)
                }
            }
        }

        val peerInfo = peerStore.getPeer(peerId) ?: PeerInfo(peerId, emptyList())
        scope.launch { _peerConnected.emit(peerInfo) }
        Logger.i("Peer connected: $peerId")
    }

    /**
     * Called when a peer disconnects.
     */
    fun onPeerDisconnected(peerId: String) {
        if (activeConnections.remove(peerId) == null) return // already removed or never tracked
        peerStore.updateLastSeen(peerId)
        updateConnectedPeers()

        val peerInfo = peerStore.getPeer(peerId) ?: PeerInfo(peerId, emptyList())
        scope.launch { _peerDisconnected.emit(peerInfo) }
        Logger.i("Peer disconnected: $peerId")
    }

    fun isConnected(peerId: String): Boolean = activeConnections.containsKey(peerId)

    fun isConnected(): Boolean = activeConnections.isNotEmpty()

    fun getConnection(peerId: String): Connection? = activeConnections[peerId]

    fun disconnectAll() {
        (activeConnections.values + pendingConnections.values).forEach { conn ->
            try {
                conn.close()
            } catch (e: Exception) {
                Logger.w("Error closing connection", e)
            }
        }
        activeConnections.clear()
        pendingConnections.clear()
        updateConnectedPeers()
    }

    private fun updateConnectedPeers() {
        _connectedPeers.value = activeConnections.keys.mapNotNull { peerStore.getPeer(it) }
    }
}
