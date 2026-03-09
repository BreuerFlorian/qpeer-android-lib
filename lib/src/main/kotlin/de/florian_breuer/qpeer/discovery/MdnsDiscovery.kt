package de.florian_breuer.qpeer.discovery

import android.content.Context
import android.net.wifi.WifiManager
import de.florian_breuer.qpeer.util.Logger
import io.libp2p.core.Host
import io.libp2p.discovery.MDnsDiscovery as Libp2pMdns
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * mDNS-based peer discovery using libp2p's native MDnsDiscovery.
 *
 * Uses the _p2p._udp.local. service tag for peer discovery
 * on the local network.
 * A WiFi multicast lock is acquired on Android to ensure multicast
 * packets are delivered.
 */
internal class MdnsDiscovery(private val context: Context) {

    companion object {
        const val SERVICE_TAG = "_p2p._udp.local."
    }

    data class DiscoveredPeer(
        val peerId: String,
        val host: String,
        val port: Int,
        val multiaddr: String,
    )

    private var mdns: Libp2pMdns? = null
    private var wifiLock: WifiManager.MulticastLock? = null

    private val _discoveredPeers = MutableSharedFlow<DiscoveredPeer>(extraBufferCapacity = 16)
    val discoveredPeers: SharedFlow<DiscoveredPeer> = _discoveredPeers.asSharedFlow()

    /**
     * Start libp2p native mDNS discovery.
     */
    fun start(host: Host) {
        stop()

        // Acquire multicast lock so Android delivers mDNS packets
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        wifiLock = wifi?.createMulticastLock("qpeer_mdns")?.apply {
            setReferenceCounted(true)
            acquire()
        }

        val localPeerId = host.peerId
        val bindAddress = getLocalNetworkAddress()

        val discovery = Libp2pMdns(host, serviceTag = SERVICE_TAG, address = bindAddress)
        discovery.newPeerFoundListeners.add { peerInfo ->
            // Don't discover ourselves
            if (peerInfo.peerId == localPeerId) return@add

            val peerIdStr = peerInfo.peerId.toBase58()
            for (addr in peerInfo.addresses) {
                val addrStr = addr.toString()
                val multiaddr = if (addrStr.contains("/p2p/")) addrStr else "$addrStr/p2p/$peerIdStr"

                // Extract host and port from multiaddr components
                val parts = addrStr.split("/")
                val ip4Index = parts.indexOf("ip4")
                val tcpIndex = parts.indexOf("tcp")
                val hostStr = if (ip4Index >= 0 && ip4Index + 1 < parts.size) parts[ip4Index + 1] else ""
                val port = if (tcpIndex >= 0 && tcpIndex + 1 < parts.size) parts[tcpIndex + 1].toIntOrNull() ?: 0 else 0

                Logger.i("mDNS discovered peer: $peerIdStr at $multiaddr")
                _discoveredPeers.tryEmit(DiscoveredPeer(peerIdStr, hostStr, port, multiaddr))
            }
        }

        discovery.start().whenComplete { _, err ->
            if (err != null) {
                Logger.w("mDNS start failed", err)
            } else {
                Logger.i("libp2p mDNS discovery started")
            }
        }
        mdns = discovery
    }

    fun stop() {
        mdns?.let { discovery ->
            try {
                discovery.stop().join()
            } catch (e: Exception) {
                Logger.w("Error stopping mDNS discovery", e)
            }
        }
        mdns = null

        wifiLock?.let {
            if (it.isHeld) it.release()
        }
        wifiLock = null
    }

    /**
     * Find a non-loopback IPv4 address for mDNS binding.
     * On Android, InetAddress.getLocalHost() often returns 127.0.0.1,
     * so we enumerate network interfaces to find the actual LAN address.
     */
    private fun getLocalNetworkAddress(): java.net.InetAddress? {
        return try {
            NetworkInterface.getNetworkInterfaces()?.toList()
                ?.flatMap { it.inetAddresses.toList() }
                ?.firstOrNull { !it.isLoopbackAddress && it is Inet4Address }
        } catch (e: Exception) {
            Logger.w("Failed to determine local network address", e)
            null
        }
    }
}
