package de.florian_breuer.qpeer

import de.florian_breuer.qpeer.api.PeerInfo
import de.florian_breuer.qpeer.auth.PeerAllowlist
import de.florian_breuer.qpeer.network.ConnectionManager
import de.florian_breuer.qpeer.storage.PeerStore
import io.libp2p.core.Connection
import io.mockk.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CompletableFuture

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionManagerTest {

    private lateinit var allowlist: PeerAllowlist
    private lateinit var peerStore: PeerStore
    private val scope = TestScope()
    private lateinit var connectionManager: ConnectionManager

    @Before
    fun setup() {
        allowlist = mockk(relaxed = true)
        peerStore = mockk(relaxed = true)
        connectionManager = ConnectionManager(scope, allowlist, peerStore)
    }

    private fun mockConnection(): Connection {
        val conn = mockk<Connection>(relaxed = true)
        // Return a future that never completes (no auto-disconnect)
        every { conn.closeFuture() } returns CompletableFuture()
        return conn
    }

    @Test
    fun `initially no peers connected`() {
        assertFalse(connectionManager.isConnected())
        assertTrue(connectionManager.connectedPeers.value.isEmpty())
    }

    @Test
    fun `onPeerConnected with allowed peer adds to active connections`() {
        every { allowlist.isAllowed("peer1") } returns true
        every { peerStore.getPeer("peer1") } returns PeerInfo("peer1", listOf("/addr1"))
        val conn = mockConnection()

        connectionManager.onPeerConnected("peer1", conn)
        scope.runCurrent()

        assertTrue(connectionManager.isConnected("peer1"))
        assertTrue(connectionManager.isConnected())
        assertSame(conn, connectionManager.getConnection("peer1"))
    }

    @Test
    fun `onPeerConnected with non-allowed peer goes to pending`() {
        every { allowlist.isAllowed("peer1") } returns false
        val conn = mockConnection()

        connectionManager.onPeerConnected("peer1", conn)
        scope.runCurrent()

        assertFalse(connectionManager.isConnected("peer1"))
        assertNull(connectionManager.getConnection("peer1"))
    }

    @Test
    fun `onPeerAuthenticated promotes pending to active`() {
        every { allowlist.isAllowed("peer1") } returns false
        val conn = mockConnection()
        connectionManager.onPeerConnected("peer1", conn)

        every { allowlist.isAllowed("peer1") } returns true
        every { peerStore.getPeer("peer1") } returns PeerInfo("peer1", emptyList())
        connectionManager.onPeerAuthenticated("peer1")
        scope.runCurrent()

        assertTrue(connectionManager.isConnected("peer1"))
        verify { allowlist.add("peer1") }
    }

    @Test
    fun `onPeerAuthFailed removes pending connection`() {
        every { allowlist.isAllowed("peer1") } returns false
        val conn = mockConnection()
        connectionManager.onPeerConnected("peer1", conn)

        connectionManager.onPeerAuthFailed("peer1", "HMAC mismatch")

        assertFalse(connectionManager.isConnected("peer1"))
        verify { conn.close() }
    }

    @Test
    fun `onPeerDisconnected removes from active connections`() {
        every { allowlist.isAllowed("peer1") } returns true
        every { peerStore.getPeer("peer1") } returns PeerInfo("peer1", emptyList())
        val conn = mockConnection()
        connectionManager.onPeerConnected("peer1", conn)
        scope.runCurrent()

        assertTrue(connectionManager.isConnected("peer1"))
        connectionManager.onPeerDisconnected("peer1")
        scope.runCurrent()

        assertFalse(connectionManager.isConnected("peer1"))
    }

    @Test
    fun `onPeerDisconnected for unknown peer is no-op`() {
        connectionManager.onPeerDisconnected("nonexistent")
        // Should not throw
    }

    @Test
    fun `connectedPeers flow updates on connect`() {
        every { allowlist.isAllowed("peer1") } returns true
        every { peerStore.getPeer("peer1") } returns PeerInfo("peer1", listOf("/addr1"))
        val conn = mockConnection()

        connectionManager.onPeerConnected("peer1", conn)
        scope.runCurrent()

        val peers = connectionManager.connectedPeers.value
        assertEquals(1, peers.size)
        assertEquals("peer1", peers[0].peerId)
    }

    @Test
    fun `connectedPeers flow updates on disconnect`() {
        every { allowlist.isAllowed("peer1") } returns true
        every { peerStore.getPeer("peer1") } returns PeerInfo("peer1", emptyList())
        val conn = mockConnection()
        connectionManager.onPeerConnected("peer1", conn)
        scope.runCurrent()

        connectionManager.onPeerDisconnected("peer1")
        scope.runCurrent()

        assertTrue(connectionManager.connectedPeers.value.isEmpty())
    }

    @Test
    fun `peerConnected event is emitted`() = scope.runTest {
        every { allowlist.isAllowed("peer1") } returns true
        every { peerStore.getPeer("peer1") } returns PeerInfo("peer1", listOf("/addr1"))
        val conn = mockConnection()

        var emitted: PeerInfo? = null
        val job = launch {
            emitted = connectionManager.peerConnected.first()
        }

        connectionManager.onPeerConnected("peer1", conn)
        runCurrent()
        job.cancel()

        assertNotNull(emitted)
        assertEquals("peer1", emitted!!.peerId)
    }

    @Test
    fun `peerDisconnected event is emitted`() = scope.runTest {
        every { allowlist.isAllowed("peer1") } returns true
        every { peerStore.getPeer("peer1") } returns PeerInfo("peer1", emptyList())
        val conn = mockConnection()
        connectionManager.onPeerConnected("peer1", conn)
        runCurrent()

        var emitted: PeerInfo? = null
        val job = launch {
            emitted = connectionManager.peerDisconnected.first()
        }

        connectionManager.onPeerDisconnected("peer1")
        runCurrent()
        job.cancel()

        assertNotNull(emitted)
        assertEquals("peer1", emitted!!.peerId)
    }

    @Test
    fun `disconnectAll closes all connections`() {
        every { allowlist.isAllowed(any()) } returns true
        every { peerStore.getPeer(any()) } returns PeerInfo("any", emptyList())
        val conn1 = mockConnection()
        val conn2 = mockConnection()
        connectionManager.onPeerConnected("peer1", conn1)
        connectionManager.onPeerConnected("peer2", conn2)
        scope.runCurrent()

        connectionManager.disconnectAll()
        scope.runCurrent()

        assertFalse(connectionManager.isConnected())
        assertTrue(connectionManager.connectedPeers.value.isEmpty())
        verify { conn1.close() }
        verify { conn2.close() }
    }

    @Test
    fun `peerStore addPeer is called on accepted connection`() {
        every { allowlist.isAllowed("peer1") } returns true
        every { peerStore.getPeer("peer1") } returns PeerInfo("peer1", emptyList())
        val conn = mockConnection()

        connectionManager.onPeerConnected("peer1", conn)
        scope.runCurrent()

        verify { peerStore.addPeer("peer1", any()) }
    }

    @Test
    fun `peerStore updateLastSeen is called on disconnect`() {
        every { allowlist.isAllowed("peer1") } returns true
        every { peerStore.getPeer("peer1") } returns PeerInfo("peer1", emptyList())
        val conn = mockConnection()
        connectionManager.onPeerConnected("peer1", conn)
        scope.runCurrent()

        connectionManager.onPeerDisconnected("peer1")
        scope.runCurrent()

        verify { peerStore.updateLastSeen("peer1") }
    }

    @Test
    fun `getConnection returns null for non-connected peer`() {
        assertNull(connectionManager.getConnection("nonexistent"))
    }

    @Test
    fun `isConnected with peerId returns correct results`() {
        assertFalse(connectionManager.isConnected("peer1"))

        every { allowlist.isAllowed("peer1") } returns true
        every { peerStore.getPeer("peer1") } returns PeerInfo("peer1", emptyList())
        connectionManager.onPeerConnected("peer1", mockConnection())
        scope.runCurrent()

        assertTrue(connectionManager.isConnected("peer1"))
        assertFalse(connectionManager.isConnected("peer2"))
    }
}
