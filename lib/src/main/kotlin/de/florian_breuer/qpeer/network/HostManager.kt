package de.florian_breuer.qpeer.network

import de.florian_breuer.qpeer.identity.IdentityManager
import de.florian_breuer.qpeer.util.Logger
import io.libp2p.core.Connection
import io.libp2p.core.ConnectionHandler
import io.libp2p.core.Host
import io.libp2p.core.dsl.host
import io.libp2p.core.multistream.ProtocolBinding
import io.libp2p.core.mux.StreamMuxerProtocol
import io.libp2p.security.noise.NoiseXXSecureChannel
import io.libp2p.transport.tcp.TcpTransport
import kotlinx.coroutines.future.await
import kotlinx.coroutines.withTimeout

/**
 * Manages the lifecycle of the jvm-libp2p Host.
 *
 * Wraps the libp2p host builder DSL and provides start/stop lifecycle,
 * protocol registration, and address management.
 */
internal class HostManager(
    private val identityManager: IdentityManager,
) {

    private var _host: Host? = null

    val host: Host
        get() = _host ?: error("Host not started. Call start() first.")

    val isStarted: Boolean get() = _host != null

    val peerId: String
        get() = identityManager.peerIdString

    val listenAddresses: List<String>
        get() = _host?.listenAddresses()?.map { it.toString() } ?: emptyList()

    /**
     * Callback for all new connections (incoming and outgoing).
     * Set this before calling [start] to receive connection notifications.
     */
    var onConnectionEstablished: ((Connection) -> Unit)? = null

    /**
     * Build and start the libp2p host.
     *
     * @param listenPort TCP port to listen on (0 for random)
     * @param listenAddress IP address to bind to
     * @param protocols Protocol bindings to register
     */
    suspend fun start(
        listenPort: Int = 0,
        listenAddress: String = "0.0.0.0",
        protocolHandlers: Map<String, ProtocolBinding<*>> = emptyMap(),
    ) {
        if (_host != null) {
            Logger.w("Host already started, stopping previous instance")
            stop()
        }

        val privKey = identityManager.privKey
        val connCallback = onConnectionEstablished

        Logger.d("Host: registering ${protocolHandlers.size} protocols: ${protocolHandlers.keys}")

        val h = host {
            identity {
                factory = { privKey }
            }
            transports {
                add(::TcpTransport)
            }
            secureChannels {
                add(::NoiseXXSecureChannel)
            }
            muxers {
                add(StreamMuxerProtocol.getYamux())
            }
            network {
                listen("/ip4/$listenAddress/tcp/$listenPort")
            }
            protocols {
                protocolHandlers.values.forEach { binding ->
                    Logger.d("Host: adding protocol binding: ${binding.protocolDescriptor.announceProtocols}")
                    @Suppress("UNCHECKED_CAST")
                    add(binding as ProtocolBinding<Any>)
                }
            }
            if (connCallback != null) {
                connectionHandlers {
                    add(object : ConnectionHandler {
                        override fun handleConnection(conn: Connection) {
                            connCallback(conn)
                        }
                    })
                }
            }
        }

        withTimeout(30_000L) {
            h.start().await()
        }
        _host = h

        Logger.i("Host started. PeerId: $peerId")
        Logger.i("Listening on: ${listenAddresses.joinToString()}")
    }

    fun stop() {
        _host?.let { h ->
            try {
                h.stop().join()
                Logger.i("Host stopped")
            } catch (e: Exception) {
                Logger.w("Error stopping host", e)
            }
        }
        _host = null
    }
}
