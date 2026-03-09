package de.florian_breuer.qpeer

import de.florian_breuer.qpeer.pairing.PairingPayload
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class PairingPayloadTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun `serialization roundtrip with all fields`() {
        val payload = PairingPayload(
            version = 2,
            pskHex = "a".repeat(64),
            expiry = 1741532400000L,
            bootstrap = listOf("/ip4/1.2.3.4/tcp/4001/p2p/12D3KooWTest"),
            relay = "/ip4/5.6.7.8/tcp/4002/p2p/12D3KooWRelay",
            desktop = "/ip4/10.0.0.1/tcp/4001/p2p/12D3KooWDesktop",
        )

        val encoded = json.encodeToString(payload)
        val decoded = json.decodeFromString<PairingPayload>(encoded)

        assertEquals(payload.version, decoded.version)
        assertEquals(payload.pskHex, decoded.pskHex)
        assertEquals(payload.expiry, decoded.expiry)
        assertEquals(payload.bootstrap, decoded.bootstrap)
        assertEquals(payload.relay, decoded.relay)
        assertEquals(payload.desktop, decoded.desktop)
    }

    @Test
    fun `serialization with minimal fields`() {
        val payload = PairingPayload(
            pskHex = "b".repeat(64),
            expiry = 1000L,
        )

        val encoded = json.encodeToString(payload)
        val decoded = json.decodeFromString<PairingPayload>(encoded)

        assertEquals(2, decoded.version)
        assertEquals("b".repeat(64), decoded.pskHex)
        assertEquals(1000L, decoded.expiry)
        assertTrue(decoded.bootstrap.isEmpty())
        assertNull(decoded.relay)
        assertNull(decoded.desktop)
    }

    @Test
    fun `default version is 2`() {
        val payload = PairingPayload(pskHex = "c".repeat(64), expiry = 0L)
        assertEquals(2, payload.version)
    }

    @Test
    fun `default bootstrap is empty`() {
        val payload = PairingPayload(pskHex = "c".repeat(64), expiry = 0L)
        assertTrue(payload.bootstrap.isEmpty())
    }

    @Test
    fun `JSON field names use SerialName annotations`() {
        val payload = PairingPayload(
            pskHex = "d".repeat(64),
            expiry = 42L,
        )
        val encoded = json.encodeToString(payload)
        assertTrue(encoded.contains("\"v\""))
        assertTrue(encoded.contains("\"psk\""))
        assertTrue(encoded.contains("\"expiry\""))
        assertFalse(encoded.contains("\"version\""))
        assertFalse(encoded.contains("\"pskHex\""))
    }

    @Test
    fun `deserialization ignores unknown keys`() {
        val jsonStr = """
            {
                "v": 2,
                "psk": "${"e".repeat(64)}",
                "expiry": 100,
                "unknown_field": "should be ignored"
            }
        """.trimIndent()

        val decoded = json.decodeFromString<PairingPayload>(jsonStr)
        assertEquals(2, decoded.version)
    }

    @Test
    fun `data class equality`() {
        val p1 = PairingPayload(pskHex = "a".repeat(64), expiry = 100L)
        val p2 = PairingPayload(pskHex = "a".repeat(64), expiry = 100L)
        assertEquals(p1, p2)
    }

    @Test
    fun `data class copy`() {
        val original = PairingPayload(pskHex = "a".repeat(64), expiry = 100L)
        val modified = original.copy(relay = "/relay/addr")
        assertNull(original.relay)
        assertEquals("/relay/addr", modified.relay)
        assertEquals(original.pskHex, modified.pskHex)
    }
}
