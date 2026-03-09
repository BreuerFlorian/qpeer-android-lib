package de.florian_breuer.qpeer

import org.junit.Assert.*
import org.junit.Test

class QPeerConfigTest {

    @Test
    fun `default config has expected values`() {
        val config = QPeerConfig()
        assertEquals(0, config.listenPort)
        assertEquals("0.0.0.0", config.listenAddress)
        assertNull(config.relayNode)
        assertTrue(config.enableMdns)
        assertEquals(5_000L, config.reconnectIntervalMs)
        assertEquals(10, config.maxReconnectAttempts)
        assertFalse(config.debugLogging)
    }

    @Test
    fun `default bootstrap nodes contains expected entry`() {
        val config = QPeerConfig()
        assertTrue(config.bootstrapNodes.isNotEmpty())
        assertTrue(config.bootstrapNodes.first().contains("bootstrap.qpeer.florian-breuer.de"))
    }

    @Test
    fun `custom config values are preserved`() {
        val config = QPeerConfig(
            listenPort = 9784,
            listenAddress = "192.168.1.1",
            bootstrapNodes = listOf("/ip4/1.2.3.4/tcp/4001"),
            relayNode = "/ip4/5.6.7.8/tcp/4002",
            enableMdns = false,
            reconnectIntervalMs = 10_000L,
            maxReconnectAttempts = 5,
            debugLogging = true,
        )
        assertEquals(9784, config.listenPort)
        assertEquals("192.168.1.1", config.listenAddress)
        assertEquals(1, config.bootstrapNodes.size)
        assertEquals("/ip4/5.6.7.8/tcp/4002", config.relayNode)
        assertFalse(config.enableMdns)
        assertEquals(10_000L, config.reconnectIntervalMs)
        assertEquals(5, config.maxReconnectAttempts)
        assertTrue(config.debugLogging)
    }

    @Test
    fun `data class copy works`() {
        val original = QPeerConfig()
        val modified = original.copy(listenPort = 1234, enableMdns = false)
        assertEquals(1234, modified.listenPort)
        assertFalse(modified.enableMdns)
        // Other fields unchanged
        assertEquals(original.listenAddress, modified.listenAddress)
        assertEquals(original.reconnectIntervalMs, modified.reconnectIntervalMs)
    }

    @Test
    fun `DEFAULT_BOOTSTRAP_NODES companion is accessible`() {
        val defaults = QPeerConfig.DEFAULT_BOOTSTRAP_NODES
        assertNotNull(defaults)
        assertTrue(defaults.isNotEmpty())
    }
}
