package de.florian_breuer.qpeer

import de.florian_breuer.qpeer.network.KeyRotationProtocol
import org.junit.Assert.*
import org.junit.Test

class KeyRotationProtocolTest {

    @Test
    fun `generateLongTermKey produces 32 bytes and 64-char hex`() {
        val (bytes, hex) = KeyRotationProtocol.generateLongTermKey()
        assertEquals(32, bytes.size)
        assertEquals(64, hex.length)
    }

    @Test
    fun `request encode and decode roundtrip`() {
        val (_, hex) = KeyRotationProtocol.generateLongTermKey()
        val encoded = KeyRotationProtocol.encodeRequest(hex)
        val decoded = KeyRotationProtocol.decodeRequest(encoded)
        assertEquals(hex, decoded.key)
    }

    @Test
    fun `ack encode and decode roundtrip`() {
        val encoded = KeyRotationProtocol.encodeAck(true)
        val decoded = KeyRotationProtocol.decodeAck(encoded)
        assertTrue(decoded.ok)

        val encodedFalse = KeyRotationProtocol.encodeAck(false)
        val decodedFalse = KeyRotationProtocol.decodeAck(encodedFalse)
        assertFalse(decodedFalse.ok)
    }
}
