package de.florian_breuer.qpeer

import de.florian_breuer.qpeer.auth.PeerAllowlist
import de.florian_breuer.qpeer.identity.SecureKeyStore
import io.mockk.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class PeerAllowlistTest {

    private lateinit var keyStore: SecureKeyStore
    private val savedSets = mutableMapOf<String, Set<String>>()

    @Before
    fun setup() {
        savedSets.clear()
        keyStore = mockk(relaxed = true)
        every { keyStore.loadStringSet(any()) } answers { savedSets[firstArg()] ?: emptySet() }
        every { keyStore.saveStringSet(any(), any()) } answers { savedSets[firstArg()] = secondArg() }
    }

    @Test
    fun `initially empty when no stored data`() {
        val allowlist = PeerAllowlist(keyStore)
        assertTrue(allowlist.isEmpty)
        assertTrue(allowlist.getAll().isEmpty())
    }

    @Test
    fun `loads existing peers from store on init`() {
        savedSets["peer_allowlist"] = setOf("peer1", "peer2")
        val allowlist = PeerAllowlist(keyStore)
        assertFalse(allowlist.isEmpty)
        assertTrue(allowlist.isAllowed("peer1"))
        assertTrue(allowlist.isAllowed("peer2"))
    }

    @Test
    fun `add makes peer allowed`() {
        val allowlist = PeerAllowlist(keyStore)
        assertFalse(allowlist.isAllowed("peer1"))
        allowlist.add("peer1")
        assertTrue(allowlist.isAllowed("peer1"))
    }

    @Test
    fun `add persists to store`() {
        val allowlist = PeerAllowlist(keyStore)
        allowlist.add("peer1")
        verify { keyStore.saveStringSet("peer_allowlist", setOf("peer1")) }
    }

    @Test
    fun `add is idempotent`() {
        val allowlist = PeerAllowlist(keyStore)
        allowlist.add("peer1")
        clearMocks(keyStore, answers = false) // clear call count
        every { keyStore.saveStringSet(any(), any()) } answers { savedSets[firstArg()] = secondArg() }
        allowlist.add("peer1") // duplicate
        verify(exactly = 0) { keyStore.saveStringSet(any(), any()) } // no extra save
    }

    @Test
    fun `remove makes peer not allowed`() {
        val allowlist = PeerAllowlist(keyStore)
        allowlist.add("peer1")
        allowlist.remove("peer1")
        assertFalse(allowlist.isAllowed("peer1"))
    }

    @Test
    fun `remove non-existent peer is no-op`() {
        val allowlist = PeerAllowlist(keyStore)
        clearMocks(keyStore, answers = false)
        every { keyStore.saveStringSet(any(), any()) } answers { savedSets[firstArg()] = secondArg() }
        allowlist.remove("nonexistent")
        verify(exactly = 0) { keyStore.saveStringSet(any(), any()) }
    }

    @Test
    fun `getAll returns copy of allowed set`() {
        val allowlist = PeerAllowlist(keyStore)
        allowlist.add("peer1")
        allowlist.add("peer2")
        val all = allowlist.getAll()
        assertEquals(setOf("peer1", "peer2"), all)
    }

    @Test
    fun `clear removes all peers`() {
        val allowlist = PeerAllowlist(keyStore)
        allowlist.add("peer1")
        allowlist.add("peer2")
        allowlist.clear()
        assertTrue(allowlist.isEmpty)
        assertTrue(allowlist.getAll().isEmpty())
    }

    @Test
    fun `replace swaps one peer for another`() {
        val allowlist = PeerAllowlist(keyStore)
        allowlist.add("oldPeer")
        allowlist.replace("oldPeer", "newPeer")
        assertFalse(allowlist.isAllowed("oldPeer"))
        assertTrue(allowlist.isAllowed("newPeer"))
    }

    @Test
    fun `replace persists to store`() {
        val allowlist = PeerAllowlist(keyStore)
        allowlist.add("oldPeer")
        allowlist.replace("oldPeer", "newPeer")
        verify { keyStore.saveStringSet("peer_allowlist", setOf("newPeer")) }
    }

    @Test
    fun `isEmpty returns false after add`() {
        val allowlist = PeerAllowlist(keyStore)
        assertTrue(allowlist.isEmpty)
        allowlist.add("peer1")
        assertFalse(allowlist.isEmpty)
    }
}
