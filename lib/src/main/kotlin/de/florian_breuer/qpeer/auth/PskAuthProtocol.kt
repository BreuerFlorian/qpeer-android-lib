package de.florian_breuer.qpeer.auth

import de.florian_breuer.qpeer.util.CryptoUtils
import de.florian_breuer.qpeer.util.Logger
import io.libp2p.core.Stream
import java.nio.ByteBuffer

/**
 * Application-level PSK authentication protocol.
 *
 * After the Noise-encrypted channel is established, peers exchange an HMAC
 * derived from the PSK and random nonces to prove they share the same secret.
 * This runs as a custom libp2p protocol: /qpeer/auth/1.0.0
 *
 * Nonce-based 3-message protocol (replay-resistant):
 * 1. Initiator sends nonce_i (32 bytes, length-prefixed)
 * 2. Responder sends nonce_r (32 bytes) + HMAC(PSK, nonce_r || nonce_i || responder || initiator)
 * 3. Initiator verifies, sends HMAC(PSK, nonce_i || nonce_r || initiator || responder)
 * 4. Responder verifies → connection authenticated
 */
internal object PskAuthProtocol {

    const val PROTOCOL_ID = "/qpeer/auth/1.0.0"
    private const val MAX_MSG_SIZE = 256
    private const val NONCE_SIZE = 32

    /**
     * Compute the nonce-based auth challenge HMAC.
     */
    fun computeChallengeWithNonce(
        pskBytes: ByteArray,
        nonceOurs: ByteArray,
        nonceTheirs: ByteArray,
        ourPeerId: String,
        theirPeerId: String,
    ): ByteArray {
        return CryptoUtils.authChallengeWithNonce(pskBytes, nonceOurs, nonceTheirs, ourPeerId, theirPeerId)
    }

    /**
     * Verify a received HMAC against the expected value using constant-time comparison.
     */
    fun verifyChallenge(received: ByteArray, expected: ByteArray): Boolean {
        return CryptoUtils.constantTimeEquals(received, expected)
    }

    /**
     * Encode data into a length-prefixed frame for transmission.
     */
    fun encodeLengthPrefixed(data: ByteArray): ByteArray {
        val buf = ByteBuffer.allocate(4 + data.size)
        buf.putInt(data.size)
        buf.put(data)
        return buf.array()
    }

    /**
     * Decode a length-prefixed frame. Returns the payload.
     */
    fun decodeLengthPrefixed(data: ByteArray): ByteArray {
        val buf = ByteBuffer.wrap(data)
        val len = buf.int
        if (len < 0 || len > MAX_MSG_SIZE) {
            throw IllegalArgumentException("Invalid message length: $len")
        }
        val payload = ByteArray(len)
        buf.get(payload)
        return payload
    }

    /**
     * Validate that a received nonce has the correct size.
     */
    fun validateNonce(nonce: ByteArray): Boolean {
        return nonce.size == NONCE_SIZE
    }

    /**
     * Generate a fresh random nonce.
     */
    fun generateNonce(): ByteArray = CryptoUtils.generateNonce()
}
