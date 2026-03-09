package de.florian_breuer.qpeer

import de.florian_breuer.qpeer.identity.SecureKeyStore
import de.florian_breuer.qpeer.storage.ConfigStore
import io.mockk.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class ConfigStoreTest {

    private lateinit var keyStore: SecureKeyStore
    private lateinit var configStore: ConfigStore
    private val savedStrings = mutableMapOf<String, String?>()
    private val savedSets = mutableMapOf<String, Set<String>>()

    @Before
    fun setup() {
        savedStrings.clear()
        savedSets.clear()
        keyStore = mockk(relaxed = true)
        every { keyStore.loadString(any()) } answers { savedStrings[firstArg()] }
        every { keyStore.saveString(any(), any()) } answers { savedStrings[firstArg()] = secondArg() }
        every { keyStore.loadStringSet(any()) } answers { savedSets[firstArg()] ?: emptySet() }
        every { keyStore.saveStringSet(any(), any()) } answers { savedSets[firstArg()] = secondArg() }
        configStore = ConfigStore(keyStore)
    }

    @Test
    fun `save and load bootstrap addrs`() {
        val addrs = listOf("/ip4/1.2.3.4/tcp/4001", "/ip4/5.6.7.8/tcp/4002")
        configStore.saveBootstrapAddrs(addrs)
        val loaded = configStore.loadBootstrapAddrs()
        assertEquals(addrs.toSet(), loaded.toSet())
    }

    @Test
    fun `load bootstrap addrs returns empty when none saved`() {
        val loaded = configStore.loadBootstrapAddrs()
        assertTrue(loaded.isEmpty())
    }

    @Test
    fun `save and load relay addr`() {
        configStore.saveRelayAddr("/ip4/5.6.7.8/tcp/4002/p2p/12D3KooWRelay")
        val loaded = configStore.loadRelayAddr()
        assertEquals("/ip4/5.6.7.8/tcp/4002/p2p/12D3KooWRelay", loaded)
    }

    @Test
    fun `load relay addr returns null when none saved`() {
        assertNull(configStore.loadRelayAddr())
    }

    @Test
    fun `save and load desktop peer ID`() {
        configStore.saveDesktopPeerId("12D3KooWTestPeerId")
        val loaded = configStore.loadDesktopPeerId()
        assertEquals("12D3KooWTestPeerId", loaded)
    }

    @Test
    fun `load desktop peer ID returns null when none saved`() {
        assertNull(configStore.loadDesktopPeerId())
    }

    @Test
    fun `save and load desktop addr`() {
        configStore.saveDesktopAddr("/ip4/10.0.0.1/tcp/9784/p2p/12D3KooWDesktop")
        val loaded = configStore.loadDesktopAddr()
        assertEquals("/ip4/10.0.0.1/tcp/9784/p2p/12D3KooWDesktop", loaded)
    }

    @Test
    fun `load desktop addr returns null when none saved`() {
        assertNull(configStore.loadDesktopAddr())
    }

    @Test
    fun `overwriting bootstrap addrs replaces previous`() {
        configStore.saveBootstrapAddrs(listOf("/ip4/1.1.1.1/tcp/4001"))
        configStore.saveBootstrapAddrs(listOf("/ip4/2.2.2.2/tcp/4001"))
        val loaded = configStore.loadBootstrapAddrs()
        assertEquals(1, loaded.size)
        assertTrue(loaded.contains("/ip4/2.2.2.2/tcp/4001"))
    }
}
