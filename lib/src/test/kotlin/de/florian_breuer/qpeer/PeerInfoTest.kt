package de.florian_breuer.qpeer

import de.florian_breuer.qpeer.api.PeerInfo
import org.junit.Assert.*
import org.junit.Test

class PeerInfoTest {

    @Test
    fun `default connectedAt and lastSeen are 0`() {
        val peer = PeerInfo("peer1", listOf("/addr1"))
        assertEquals(0L, peer.connectedAt)
        assertEquals(0L, peer.lastSeen)
    }

    @Test
    fun `data class equality`() {
        val p1 = PeerInfo("peer1", listOf("/addr1"), connectedAt = 100, lastSeen = 200)
        val p2 = PeerInfo("peer1", listOf("/addr1"), connectedAt = 100, lastSeen = 200)
        assertEquals(p1, p2)
    }

    @Test
    fun `data class inequality on different peerId`() {
        val p1 = PeerInfo("peer1", listOf("/addr1"))
        val p2 = PeerInfo("peer2", listOf("/addr1"))
        assertNotEquals(p1, p2)
    }

    @Test
    fun `data class inequality on different addresses`() {
        val p1 = PeerInfo("peer1", listOf("/addr1"))
        val p2 = PeerInfo("peer1", listOf("/addr2"))
        assertNotEquals(p1, p2)
    }

    @Test
    fun `data class copy preserves unchanged fields`() {
        val original = PeerInfo("peer1", listOf("/addr1"), connectedAt = 100, lastSeen = 200)
        val modified = original.copy(lastSeen = 300)
        assertEquals("peer1", modified.peerId)
        assertEquals(listOf("/addr1"), modified.addresses)
        assertEquals(100L, modified.connectedAt)
        assertEquals(300L, modified.lastSeen)
    }

    @Test
    fun `empty addresses list is valid`() {
        val peer = PeerInfo("peer1", emptyList())
        assertTrue(peer.addresses.isEmpty())
    }

    @Test
    fun `multiple addresses are preserved`() {
        val addrs = listOf("/addr1", "/addr2", "/addr3")
        val peer = PeerInfo("peer1", addrs)
        assertEquals(3, peer.addresses.size)
        assertEquals(addrs, peer.addresses)
    }
}
