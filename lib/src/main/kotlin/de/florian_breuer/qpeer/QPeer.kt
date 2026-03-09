package de.florian_breuer.qpeer

import android.content.Context
import de.florian_breuer.qpeer.api.*
import de.florian_breuer.qpeer.auth.PeerAllowlist
import de.florian_breuer.qpeer.auth.PskAuthProtocol
import de.florian_breuer.qpeer.discovery.DiscoveryManager
import de.florian_breuer.qpeer.identity.IdentityManager
import de.florian_breuer.qpeer.identity.SecureKeyStore
import de.florian_breuer.qpeer.nat.NatManager
import de.florian_breuer.qpeer.network.*
import de.florian_breuer.qpeer.pairing.PairingPayload
import de.florian_breuer.qpeer.pairing.QrCodeParser
import de.florian_breuer.qpeer.storage.ConfigStore
import de.florian_breuer.qpeer.storage.PeerStore
import de.florian_breuer.qpeer.util.CryptoUtils
import de.florian_breuer.qpeer.util.Logger
import io.libp2p.core.PeerId
import io.libp2p.core.multiformats.Multiaddr
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.future.await

/**
 * QPeer — easy-to-use P2P communication library for Android.
 *
 * ## Quick Start
 * ```kotlin
 * // Initialize
 * val qpeer = QPeer.create(context)
 * qpeer.start()
 *
 * // Join from scanned QR data (scan the desktop's QR code)
 * val pin = qpeer.joinFromScannedPayload(scannedJsonString)
 *
 * // Send messages
 * qpeer.send(peerId, "Hello!".toByteArray())
 *
 * // Receive messages
 * qpeer.messages.collect { msg ->
 *     println("From ${msg.fromPeerId}: ${String(msg.data)}")
 * }
 *
 * // Cleanup
 * qpeer.stop()
 * ```
 */
class QPeer private constructor(
    private val context: Context,
    private val config: QPeerConfig,
) {

    // Internal components
    private val keyStore = SecureKeyStore(context)
    private val identityManager = IdentityManager(keyStore)
    private val peerStore = PeerStore(keyStore)
    private val configStore = ConfigStore(keyStore)
    private val allowlist = PeerAllowlist(keyStore)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val hostManager = HostManager(identityManager)
    private val connectionManager = ConnectionManager(scope, allowlist, peerStore)
    private val streamHandler = StreamHandler(scope)
    private val discoveryManager = DiscoveryManager(context, scope, allowlist)
    private val natManager = NatManager(scope)
    private val reconnectionManager = ReconnectionManager(
        scope = scope,
        initialDelayMs = config.reconnectIntervalMs,
    )

    @Volatile
    private var currentPskBytes: ByteArray? = null

    // Tracks the single discovery collection coroutine to avoid leaks
    private var discoveryCollectionJob: Job? = null

    // Auth protocol handler — proves PSK knowledge to the desktop via HMAC challenge-response
    private val authProtocolHandler = AuthProtocolHandler(
        pskProvider = {
            val psk = currentPskBytes
            Logger.d("Auth: pskProvider called, psk=${if (psk != null) "${psk.size} bytes" else "NULL"}")
            psk
        },
        localPeerIdProvider = {
            val id = identityManager.peerIdString
            Logger.d("Auth: localPeerIdProvider called, id=$id")
            id
        },
        onAuthSuccess = { peerId ->
            Logger.i("Auth: SUCCESS callback for $peerId")
            connectionManager.onPeerAuthenticated(peerId)
        },
        onAuthFailure = { peerId, reason ->
            Logger.w("Auth: FAILURE callback for $peerId: $reason")
            connectionManager.onPeerAuthFailed(peerId, reason)
            listeners.forEach {
                it.onError(QPeerException.PskRejected())
            }
        },
    )

    // Key rotation handler — receives new long-term PSK from desktop after pairing
    private val keyRotationHandler = KeyRotationHandler(
        secureKeyStore = keyStore,
        onKeyRotated = { newPsk ->
            currentPskBytes = newPsk
            Logger.i("Long-term PSK received via key rotation")
        },
    )
    private val listeners = mutableListOf<QPeerListener>()

    // Public state flows
    private val _state = MutableStateFlow<QPeerState>(QPeerState.Stopped)

    /** Current node state. */
    val state: StateFlow<QPeerState> = _state.asStateFlow()

    /** Currently connected peers. */
    val connectedPeers: StateFlow<List<PeerInfo>> = connectionManager.connectedPeers

    /** Allowed (trusted) peers. */
    val allowedPeers: List<PeerInfo>
        get() = allowlist.getAll().map { id ->
            peerStore.getPeer(id) ?: PeerInfo(id, emptyList())
        }

    /** Incoming message stream. */
    val messages: SharedFlow<IncomingMessage> = streamHandler.incomingMessages

    /** This node's PeerID. */
    val localPeerId: String
        get() = identityManager.peerIdString

    /** Whether the node is currently connected to any peer. */
    val isConnected: Boolean
        get() = connectionManager.isConnected()

    companion object {
        /**
         * Create a new QPeer instance.
         *
         * @param context Android context (application context recommended)
         * @param config Configuration options
         */
        @JvmStatic
        @JvmOverloads
        fun create(
            context: Context,
            config: QPeerConfig = QPeerConfig(),
        ): QPeer {
            return QPeer(context.applicationContext, config)
        }
    }

    // ─── Lifecycle ───────────────────────────────────────────────

    /**
     * Start the P2P node.
     * Initializes identity, starts the libp2p host, and begins discovery.
     */
    suspend fun start() {
        if (_state.value.isRunning) throw QPeerException.AlreadyStarted()

        setState(QPeerState.Starting)
        Logger.enabled = config.debugLogging

        try {
            // Initialize identity
            identityManager.loadOrCreate()

            // Register incoming connection handler so we detect desktop-initiated
            // connections (e.g. when the desktop dials us via mDNS in listen mode).
            // Only accept connections from allowlisted peers.
            hostManager.onConnectionEstablished = { conn ->
                val remotePeerId = conn.secureSession().remoteId.toBase58()
                if (allowlist.isAllowed(remotePeerId)) {
                    Logger.i("Host: incoming connection from allowlisted peer $remotePeerId")
                    connectionManager.onPeerConnected(remotePeerId, conn)
                } else {
                    Logger.d("Host: ignoring connection from non-allowlisted peer $remotePeerId")
                }
            }

            // Start libp2p host with all protocol handlers
            hostManager.start(
                listenPort = config.listenPort,
                listenAddress = config.listenAddress,
                protocolHandlers = mapOf(
                    StreamHandler.PROTOCOL_ID to streamHandler.createBinding(),
                    PskAuthProtocol.PROTOCOL_ID to authProtocolHandler.createBinding(),
                    KeyRotationProtocol.PROTOCOL_ID to keyRotationHandler.createBinding(),
                ),
            )

            // Setup connection event forwarding
            setupConnectionEvents()

            // Load persisted PSK if available
            currentPskBytes = keyStore.loadLongTermPsk() ?: keyStore.loadPsk()

            // Start mDNS discovery if enabled
            if (config.enableMdns) {
                startDiscovery()
            }

            // Setup reconnection handler
            setupReconnection()

            // Collect incoming messages and forward to listeners
            scope.launch {
                messages.collect { msg ->
                    listeners.forEach { it.onMessageReceived(msg) }
                }
            }

            setState(QPeerState.Running)
            Logger.i("QPeer started. PeerId: $localPeerId")
        } catch (e: Exception) {
            setState(QPeerState.Error(e))
            throw QPeerException.InternalError("Failed to start: ${e.message}", e)
        }
    }

    /**
     * Stop the P2P node and release all resources.
     */
    fun stop() {
        reconnectionManager.stopReconnecting()
        discoveryCollectionJob?.cancel()
        discoveryCollectionJob = null
        discoveryManager.stop()
        connectionManager.disconnectAll()
        hostManager.stop()
        scope.coroutineContext[Job]?.cancelChildren()
        setState(QPeerState.Stopped)
        Logger.i("QPeer stopped")
    }

    // ─── Pairing ─────────────────────────────────────────────────

    /**
     * Join a P2P swarm using data from a scanned QR code.
     *
     * @param scannedPayload Raw JSON string from QR code scan
     * @return 4-digit PIN for visual confirmation
     */
    suspend fun joinFromScannedPayload(scannedPayload: String): String {
        ensureStarted()

        val payload = QrCodeParser.parse(scannedPayload)
        return joinFromPayload(payload)
    }

    /**
     * Join using a pre-parsed pairing payload.
     */
    suspend fun joinFromPayload(payload: PairingPayload): String {
        ensureStarted()
        setState(QPeerState.Pairing)

        val pskBytes = CryptoUtils.hexToPsk(payload.pskHex)
        currentPskBytes = pskBytes
        keyStore.savePsk(pskBytes)
        Logger.i("QPeer: PSK set (${pskBytes.size} bytes), currentPskBytes != null: ${currentPskBytes != null}")

        // Store bootstrap and relay info
        if (payload.bootstrap.isNotEmpty()) {
            configStore.saveBootstrapAddrs(payload.bootstrap)
        }
        payload.relay?.let { configStore.saveRelayAddr(it) }
        payload.desktop?.let { addr ->
            configStore.saveDesktopAddr(addr)
            // Extract desktop PeerID from multiaddr
            val peerId = addr.substringAfterLast("/p2p/", "")
            if (peerId.isNotEmpty()) {
                configStore.saveDesktopPeerId(peerId)
            }
        }

        // Try to connect to the desktop
        val connected = tryConnectToDesktop(payload)

        val pin = CryptoUtils.derivePinFromPsk(pskBytes)
        listeners.forEach { it.onPairingCodeAvailable(pin) }

        if (connected) {
            setState(QPeerState.Running)
        }

        return pin
    }

    // ─── Messaging ───────────────────────────────────────────────

    /**
     * Send data to a connected peer.
     *
     * @param peerId Target peer's ID string
     * @param data Bytes to send
     */
    suspend fun send(peerId: String, data: ByteArray) {
        ensureStarted()

        if (!connectionManager.isConnected(peerId)) {
            throw QPeerException.ConnectionLost()
        }

        try {
            withContext(Dispatchers.IO) {
                streamHandler.send(
                    hostManager.host,
                    PeerId.fromBase58(peerId),
                    data,
                ).get()
            }
        } catch (e: Exception) {
            // If the send failed, the connection is likely dead — clean up stale state
            connectionManager.onPeerDisconnected(peerId)
            throw QPeerException.ConnectionLost()
        }
    }

    /**
     * Send a string message (convenience method).
     */
    suspend fun send(peerId: String, message: String) {
        send(peerId, message.toByteArray(Charsets.UTF_8))
    }

    /**
     * Broadcast data to all connected peers.
     */
    suspend fun broadcast(data: ByteArray) {
        val peers = connectedPeers.value
        peers.forEach { peer ->
            try {
                send(peer.peerId, data)
            } catch (e: Exception) {
                Logger.w("Failed to send to ${peer.peerId}", e)
            }
        }
    }

    // ─── Peer Management ─────────────────────────────────────────

    /**
     * Remove a peer from the allowlist and disconnect if connected.
     */
    fun removePeer(peerId: String) {
        allowlist.remove(peerId)
        peerStore.removePeer(peerId)
        connectionManager.getConnection(peerId)?.close()
    }

    /**
     * Get the 4-digit confirmation PIN for the current PSK.
     */
    fun getPairingPin(): String? {
        return currentPskBytes?.let { CryptoUtils.derivePinFromPsk(it) }
    }

    // ─── Listener API ────────────────────────────────────────────

    fun addListener(listener: QPeerListener) {
        listeners.add(listener)
    }

    fun removeListener(listener: QPeerListener) {
        listeners.remove(listener)
    }

    // ─── Reconnection ────────────────────────────────────────────

    /**
     * Manually trigger reconnection to a known peer.
     *
     * Tries stored addresses first, then falls back to mDNS discovery.
     */
    suspend fun reconnect(peerId: String, timeoutMs: Long = 30_000L): Boolean {
        ensureStarted()

        // If already connected (e.g. via incoming connection handler), nothing to do
        if (connectionManager.isConnected(peerId)) {
            Logger.i("Already connected to $peerId, skipping reconnect")
            return true
        }

        val psk = keyStore.loadLongTermPsk() ?: keyStore.loadPsk()
        if (psk == null) {
            Logger.w("No PSK available for reconnection")
            return false
        }

        currentPskBytes = psk

        val lastAddrs = peerStore.getAddresses(peerId).map { addr ->
            if (addr.contains("/p2p/")) addr else "$addr/p2p/$peerId"
        }
        val relayAddr = configStore.loadRelayAddr()

        // Try stored addresses + relay
        val result = natManager.connectWithFallback(
            host = hostManager.host,
            directAddrs = lastAddrs,
            relayAddr = relayAddr,
            targetPeerId = peerId,
        )

        if (result != null) {
            connectionManager.onPeerConnected(peerId, result.connection)
            return true
        }

        // Stored addresses failed — try targeted mDNS/DHT discovery
        val bootstraps = (config.bootstrapNodes + configStore.loadBootstrapAddrs()).distinct()
        val discovered = discoveryManager.findPeer(
            host = hostManager.host,
            targetPeerId = peerId,
            bootstrapAddrs = bootstraps,
            lastKnownAddrs = lastAddrs,
            timeoutMs = 10_000L,
        )

        if (discovered != null) {
            return try {
                val conn = withTimeout(15_000L) {
                    hostManager.host.network
                        .connect(Multiaddr(discovered.multiaddr))
                        .await()
                }
                connectionManager.onPeerConnected(peerId, conn)
                true
            } catch (e: Exception) {
                Logger.d("Discovery-based reconnect failed: ${e.message}")
                false
            }
        }

        return false
    }

    // ─── Internal ────────────────────────────────────────────────

    private fun ensureStarted() {
        if (!_state.value.isRunning && _state.value !is QPeerState.Starting) {
            throw QPeerException.NotStarted()
        }
    }

    private fun setState(newState: QPeerState) {
        _state.value = newState
        listeners.forEach { it.onStateChanged(newState) }
    }

    private fun setupConnectionEvents() {
        // Forward connection events from the host
        scope.launch {
            connectionManager.peerConnected.collect { peer ->
                listeners.forEach { it.onPeerConnected(peer) }
                reconnectionManager.stopReconnecting()
            }
        }

        scope.launch {
            connectionManager.peerDisconnected.collect { peer ->
                listeners.forEach { it.onPeerDisconnected(peer) }

                // Restart mDNS discovery to find the peer on its new address.
                if (config.enableMdns) {
                    startDiscovery()
                }

                // Start reconnection attempts (stored addresses + relay fallback)
                reconnectionManager.startReconnecting()
            }
        }
    }

    private fun startDiscovery() {
        val bootstraps = (config.bootstrapNodes + configStore.loadBootstrapAddrs()).distinct()
        val lastKnownAddrs = peerStore.getAllPeers().associate { it.peerId to it.addresses }

        // Restarts mDNS + bootstrap (safe to call multiple times;
        // DiscoveryManager.start() stops the previous round first).
        discoveryManager.start(
            host = hostManager.host,
            bootstrapAddrs = bootstraps,
            lastKnownAddrs = lastKnownAddrs,
        )

        // Set up the collection coroutine exactly once. The SharedFlow
        // survives mDNS restarts, so a single collector is sufficient.
        if (discoveryCollectionJob?.isActive != true) {
            discoveryCollectionJob = scope.launch {
                discoveryManager.discoveredPeers.collect { discovered ->
                    if (allowlist.isAllowed(discovered.peerId) && !connectionManager.isConnected(discovered.peerId)) {
                        Logger.i("Discovered peer ${discovered.peerId} via ${discovered.source}, connecting...")
                        try {
                            val conn = withTimeout(15_000L) {
                                hostManager.host.network
                                    .connect(Multiaddr(discovered.multiaddr))
                                    .await()
                            }
                            connectionManager.onPeerConnected(discovered.peerId, conn)
                        } catch (e: Exception) {
                            Logger.d("Failed to connect to discovered peer ${discovered.peerId}: ${e.message}")
                        }
                    }
                }
            }
        }
    }

    private suspend fun tryConnectToDesktop(payload: PairingPayload): Boolean {
        val addrsToTry = mutableListOf<String>()

        // Desktop's direct address from QR
        payload.desktop?.let { addrsToTry.add(it) }
        Logger.i("QPeer: tryConnectToDesktop addrs=$addrsToTry")

        // Try relay
        val relayAddr = payload.relay

        val result = natManager.connectWithFallback(
            host = hostManager.host,
            directAddrs = addrsToTry,
            relayAddr = relayAddr,
            targetPeerId = payload.desktop?.substringAfterLast("/p2p/", ""),
        )

        Logger.i("QPeer: connectWithFallback result: ${result?.addr}")

        if (result != null) {
            val peerId = payload.desktop?.substringAfterLast("/p2p/", "")
            if (peerId != null) {
                Logger.i("QPeer: registering connection for peer $peerId")
                connectionManager.onPeerConnected(peerId, result.connection)
            }
            return true
        }

        // Start discovery to find the desktop via mDNS or bootstrap
        startDiscovery()

        return false
    }

    private fun setupReconnection() {
        reconnectionManager.onReconnectAttempt = { attempt ->
            val targetPeerId = configStore.loadDesktopPeerId()
            if (targetPeerId != null) {
                // The incoming connection handler may have already connected us
                if (connectionManager.isConnected(targetPeerId)) {
                    true
                } else {
                    try {
                        reconnect(targetPeerId)
                    } catch (e: Exception) {
                        Logger.w("Reconnect attempt $attempt failed", e)
                        false
                    }
                }
            } else {
                false
            }
        }
    }

}
