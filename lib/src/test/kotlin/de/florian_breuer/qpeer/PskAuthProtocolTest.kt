package de.florian_breuer.qpeer

import de.florian_breuer.qpeer.auth.PskAuthProtocol
import de.florian_breuer.qpeer.util.CryptoUtils
import org.junit.Assert.*
import org.junit.Test

class PskAuthProtocolTest {

    @Test
    fun `computeChallengeWithNonce is deterministic for same inputs`() {
        val psk = CryptoUtils.generatePsk()
        val nonceA = CryptoUtils.generateNonce()
        val nonceB = CryptoUtils.generateNonce()
        val c1 = PskAuthProtocol.computeChallengeWithNonce(psk, nonceA, nonceB, "peerA", "peerB")
        val c2 = PskAuthProtocol.computeChallengeWithNonce(psk, nonceA, nonceB, "peerA", "peerB")
        assertArrayEquals(c1, c2)
    }

    @Test
    fun `computeChallengeWithNonce differs for different PSKs`() {
        val psk1 = CryptoUtils.generatePsk()
        val psk2 = CryptoUtils.generatePsk()
        val nonceA = CryptoUtils.generateNonce()
        val nonceB = CryptoUtils.generateNonce()
        val c1 = PskAuthProtocol.computeChallengeWithNonce(psk1, nonceA, nonceB, "peerA", "peerB")
        val c2 = PskAuthProtocol.computeChallengeWithNonce(psk2, nonceA, nonceB, "peerA", "peerB")
        assertFalse(c1.contentEquals(c2))
    }

    @Test
    fun `computeChallengeWithNonce differs for swapped nonces`() {
        val psk = CryptoUtils.generatePsk()
        val nonceA = CryptoUtils.generateNonce()
        val nonceB = CryptoUtils.generateNonce()
        val c1 = PskAuthProtocol.computeChallengeWithNonce(psk, nonceA, nonceB, "peerA", "peerB")
        val c2 = PskAuthProtocol.computeChallengeWithNonce(psk, nonceB, nonceA, "peerA", "peerB")
        assertFalse(c1.contentEquals(c2))
    }

    @Test
    fun `computeChallengeWithNonce differs for swapped peer IDs`() {
        val psk = CryptoUtils.generatePsk()
        val nonceA = CryptoUtils.generateNonce()
        val nonceB = CryptoUtils.generateNonce()
        val c1 = PskAuthProtocol.computeChallengeWithNonce(psk, nonceA, nonceB, "peerA", "peerB")
        val c2 = PskAuthProtocol.computeChallengeWithNonce(psk, nonceA, nonceB, "peerB", "peerA")
        assertFalse(c1.contentEquals(c2))
    }

    @Test
    fun `encodeLengthPrefixed and decodeLengthPrefixed roundtrip`() {
        val data = "hello world".toByteArray()
        val encoded = PskAuthProtocol.encodeLengthPrefixed(data)
        val decoded = PskAuthProtocol.decodeLengthPrefixed(encoded)
        assertArrayEquals(data, decoded)
    }

    @Test
    fun `encodeLengthPrefixed produces correct format`() {
        val data = byteArrayOf(1, 2, 3)
        val encoded = PskAuthProtocol.encodeLengthPrefixed(data)
        assertEquals(7, encoded.size) // 4 bytes length + 3 bytes data
        assertEquals(0, encoded[0].toInt())
        assertEquals(0, encoded[1].toInt())
        assertEquals(0, encoded[2].toInt())
        assertEquals(3, encoded[3].toInt())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `decodeLengthPrefixed rejects negative length`() {
        val buf = java.nio.ByteBuffer.allocate(8)
        buf.putInt(-1)
        buf.putInt(0)
        PskAuthProtocol.decodeLengthPrefixed(buf.array())
    }

    @Test
    fun `validateNonce accepts 32 byte nonce`() {
        val nonce = ByteArray(32)
        assertTrue(PskAuthProtocol.validateNonce(nonce))
    }

    @Test
    fun `validateNonce rejects wrong size`() {
        assertFalse(PskAuthProtocol.validateNonce(ByteArray(16)))
        assertFalse(PskAuthProtocol.validateNonce(ByteArray(0)))
        assertFalse(PskAuthProtocol.validateNonce(ByteArray(64)))
    }

    @Test
    fun `generateNonce produces 32 bytes`() {
        val nonce = PskAuthProtocol.generateNonce()
        assertEquals(32, nonce.size)
    }

    @Test
    fun `generateNonce produces different values each call`() {
        val n1 = PskAuthProtocol.generateNonce()
        val n2 = PskAuthProtocol.generateNonce()
        assertFalse(n1.contentEquals(n2))
    }

    @Test
    fun `verifyChallenge succeeds for matching`() {
        val psk = CryptoUtils.generatePsk()
        val nonceA = CryptoUtils.generateNonce()
        val nonceB = CryptoUtils.generateNonce()
        val c1 = PskAuthProtocol.computeChallengeWithNonce(psk, nonceA, nonceB, "peerA", "peerB")
        val c2 = PskAuthProtocol.computeChallengeWithNonce(psk, nonceA, nonceB, "peerA", "peerB")
        assertTrue(PskAuthProtocol.verifyChallenge(c1, c2))
    }

    @Test
    fun `verifyChallenge fails for mismatched`() {
        val c1 = CryptoUtils.generatePsk()
        val c2 = CryptoUtils.generatePsk()
        assertFalse(PskAuthProtocol.verifyChallenge(c1, c2))
    }

    @Test
    fun `PROTOCOL_ID is correct`() {
        assertEquals("/qpeer/auth/1.0.0", PskAuthProtocol.PROTOCOL_ID)
    }
}
