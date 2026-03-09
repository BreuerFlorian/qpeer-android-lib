package de.florian_breuer.qpeer

import de.florian_breuer.qpeer.identity.SecureKeyStore
import de.florian_breuer.qpeer.storage.PeerStore
import io.mockk.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class PeerStoreTest {

    private lateinit var keyStore: SecureKeyStore
    private val savedStrings = mutableMapOf<String, String?>()

    @Before
    fun setup() {
        savedStrings.clear()
        keyStore = mockk(relaxed = true)
        every { keyStore.loadString(any()) } answers { savedStrings[firstArg()] }
        every { keyStore.saveString(any(), any()) } answers { savedStrings[firstArg()] = secondArg() }
    }

    private fun createStore() = PeerStore(keyStore)

    @Test
    fun `initially empty when no stored data`() {
        val store = createStore()
        assertTrue(store.getAllPeers().isEmpty())
    }

    @Test
    fun `addPeer and getPeer roundtrip`() {
        val store = createStore()
        store.addPeer("peer1", listOf("/ip4/1.2.3.4/tcp/5000"))
        val peer = store.getPeer("peer1")
        assertNotNull(peer)
        assertEquals("peer1", peer!!.peerId)
        assertEquals(listOf("/ip4/1.2.3.4/tcp/5000"), peer.addresses)
    }

    @Test
    fun `addPeer updates lastSeen on repeated add`() {
        val store = createStore()
        store.addPeer("peer1")
        val first = store.getPeer("peer1")!!
        Thread.sleep(10)
        store.addPeer("peer1")
        val second = store.getPeer("peer1")!!
        assertTrue(second.lastSeen >= first.lastSeen)
        // firstSeen should be preserved
        assertEquals(first.connectedAt, second.connectedAt)
    }

    @Test
    fun `addPeer preserves existing addresses when new list is empty`() {
        val store = createStore()
        store.addPeer("peer1", listOf("/ip4/1.2.3.4/tcp/5000"))
        store.addPeer("peer1") // empty addresses
        val peer = store.getPeer("peer1")!!
        assertEquals(listOf("/ip4/1.2.3.4/tcp/5000"), peer.addresses)
    }

    @Test
    fun `updateAddresses changes stored addresses`() {
        val store = createStore()
        store.addPeer("peer1", listOf("/ip4/1.2.3.4/tcp/5000"))
        store.updateAddresses("peer1", listOf("/ip4/10.0.0.1/tcp/9784"))
        val peer = store.getPeer("peer1")!!
        assertEquals(listOf("/ip4/10.0.0.1/tcp/9784"), peer.addresses)
    }

    @Test
    fun `updateAddresses on non-existent peer is no-op`() {
        val store = createStore()
        store.updateAddresses("nonexistent", listOf("/ip4/1.2.3.4/tcp/5000"))
        assertNull(store.getPeer("nonexistent"))
    }

    @Test
    fun `updateLastSeen updates timestamp`() {
        val store = createStore()
        store.addPeer("peer1")
        val first = store.getPeer("peer1")!!
        Thread.sleep(10)
        store.updateLastSeen("peer1")
        val second = store.getPeer("peer1")!!
        assertTrue(second.lastSeen >= first.lastSeen)
    }

    @Test
    fun `updateLastSeen on non-existent peer is no-op`() {
        val store = createStore()
        store.updateLastSeen("nonexistent") // should not throw
    }

    @Test
    fun `removePeer removes the peer`() {
        val store = createStore()
        store.addPeer("peer1")
        assertTrue(store.hasPeer("peer1"))
        store.removePeer("peer1")
        assertFalse(store.hasPeer("peer1"))
        assertNull(store.getPeer("peer1"))
    }

    @Test
    fun `getAllPeers returns all stored peers`() {
        val store = createStore()
        store.addPeer("peer1")
        store.addPeer("peer2")
        store.addPeer("peer3")
        val all = store.getAllPeers()
        assertEquals(3, all.size)
        assertEquals(setOf("peer1", "peer2", "peer3"), all.map { it.peerId }.toSet())
    }

    @Test
    fun `hasPeer returns correct results`() {
        val store = createStore()
        assertFalse(store.hasPeer("peer1"))
        store.addPeer("peer1")
        assertTrue(store.hasPeer("peer1"))
    }

    @Test
    fun `getAddresses returns addresses for known peer`() {
        val store = createStore()
        store.addPeer("peer1", listOf("/ip4/1.2.3.4/tcp/5000", "/ip4/10.0.0.1/tcp/9784"))
        val addrs = store.getAddresses("peer1")
        assertEquals(2, addrs.size)
    }

    @Test
    fun `getAddresses returns empty for unknown peer`() {
        val store = createStore()
        assertTrue(store.getAddresses("nonexistent").isEmpty())
    }

    @Test
    fun `persistence - save is called on mutations`() {
        val store = createStore()
        store.addPeer("peer1")
        verify(atLeast = 1) { keyStore.saveString("known_peers", any()) }
    }

    @Test
    fun `persistence - data survives reload from store`() {
        val store = createStore()
        store.addPeer("peer1", listOf("/ip4/1.2.3.4/tcp/5000"))

        // Create a new store from the same backing data
        val store2 = createStore()
        val peer = store2.getPeer("peer1")
        assertNotNull(peer)
        assertEquals("peer1", peer!!.peerId)
        assertEquals(listOf("/ip4/1.2.3.4/tcp/5000"), peer.addresses)
    }
}
