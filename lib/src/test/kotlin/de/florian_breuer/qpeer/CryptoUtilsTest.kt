package de.florian_breuer.qpeer

import de.florian_breuer.qpeer.util.CryptoUtils
import org.junit.Assert.*
import org.junit.Test

class CryptoUtilsTest {

    @Test
    fun `generatePsk produces 32 bytes`() {
        val psk = CryptoUtils.generatePsk()
        assertEquals(32, psk.size)
    }

    @Test
    fun `generatePsk produces different values each call`() {
        val a = CryptoUtils.generatePsk()
        val b = CryptoUtils.generatePsk()
        assertFalse(a.contentEquals(b))
    }

    @Test
    fun `pskToHex produces 64 lowercase hex characters`() {
        val psk = CryptoUtils.generatePsk()
        val hex = CryptoUtils.pskToHex(psk)
        assertEquals(64, hex.length)
        assertTrue(hex.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun `hexToPsk roundtrips correctly`() {
        val original = CryptoUtils.generatePsk()
        val hex = CryptoUtils.pskToHex(original)
        val restored = CryptoUtils.hexToPsk(hex)
        assertArrayEquals(original, restored)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `hexToPsk rejects wrong length`() {
        CryptoUtils.hexToPsk("abcd")
    }

    @Test
    fun `buildPskProtectorBytes has correct format`() {
        val hex = "a".repeat(64)
        val bytes = CryptoUtils.buildPskProtectorBytes(hex)
        val str = String(bytes, Charsets.UTF_8)
        assertTrue(str.startsWith("/key/swarm/psk/1.0.0/\n/base16/\n"))
        assertTrue(str.endsWith("$hex\n"))
    }

    @Test
    fun `derivePinFromPsk produces 4-digit string`() {
        val psk = CryptoUtils.generatePsk()
        val pin = CryptoUtils.derivePinFromPsk(psk)
        assertEquals(4, pin.length)
        assertTrue(pin.all { it.isDigit() })
    }

    @Test
    fun `derivePinFromPsk is deterministic`() {
        val psk = CryptoUtils.generatePsk()
        val pin1 = CryptoUtils.derivePinFromPsk(psk)
        val pin2 = CryptoUtils.derivePinFromPsk(psk)
        assertEquals(pin1, pin2)
    }

    @Test
    fun `hmacSha256 produces 32 bytes`() {
        val key = CryptoUtils.generatePsk()
        val data = "test data".toByteArray()
        val hmac = CryptoUtils.hmacSha256(key, data)
        assertEquals(32, hmac.size)
    }

    @Test
    fun `hmacSha256 is deterministic`() {
        val key = CryptoUtils.generatePsk()
        val data = "test data".toByteArray()
        val h1 = CryptoUtils.hmacSha256(key, data)
        val h2 = CryptoUtils.hmacSha256(key, data)
        assertArrayEquals(h1, h2)
    }

    @Test
    fun `hmacSha256 different keys produce different results`() {
        val k1 = CryptoUtils.generatePsk()
        val k2 = CryptoUtils.generatePsk()
        val data = "test data".toByteArray()
        assertFalse(CryptoUtils.hmacSha256(k1, data).contentEquals(CryptoUtils.hmacSha256(k2, data)))
    }

    @Test
    fun `dhtNamespaceKey is deterministic and PSK-dependent`() {
        val psk = CryptoUtils.generatePsk()
        val peerId = "12D3KooWTestPeerId"
        val k1 = CryptoUtils.dhtNamespaceKey(psk, peerId)
        val k2 = CryptoUtils.dhtNamespaceKey(psk, peerId)
        assertArrayEquals(k1, k2)

        val otherPsk = CryptoUtils.generatePsk()
        val k3 = CryptoUtils.dhtNamespaceKey(otherPsk, peerId)
        assertFalse(k1.contentEquals(k3))
    }

    @Test
    fun `constantTimeEquals works correctly`() {
        val a = byteArrayOf(1, 2, 3, 4)
        val b = byteArrayOf(1, 2, 3, 4)
        val c = byteArrayOf(1, 2, 3, 5)
        val d = byteArrayOf(1, 2, 3)

        assertTrue(CryptoUtils.constantTimeEquals(a, b))
        assertFalse(CryptoUtils.constantTimeEquals(a, c))
        assertFalse(CryptoUtils.constantTimeEquals(a, d))
    }
}
