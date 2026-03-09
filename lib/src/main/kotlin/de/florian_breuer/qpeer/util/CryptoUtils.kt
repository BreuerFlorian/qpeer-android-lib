package de.florian_breuer.qpeer.util

import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

internal object CryptoUtils {

    private val secureRandom = SecureRandom()

    fun generatePsk(): ByteArray {
        val psk = ByteArray(32)
        secureRandom.nextBytes(psk)
        return psk
    }

    fun pskToHex(psk: ByteArray): String {
        return psk.joinToString("") { "%02x".format(it) }
    }

    fun hexToBytes(hex: String): ByteArray {
        require(hex.length % 2 == 0) { "Hex string must have even length" }
        return hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }

    fun hexToPsk(hex: String): ByteArray {
        require(hex.length == 64) { "PSK hex must be 64 characters" }
        return hexToBytes(hex)
    }

    /**
     * Build the libp2p PSK protector format:
     * /key/swarm/psk/1.0.0/\n/base16/\n<64 hex chars>\n
     */
    fun buildPskProtectorBytes(pskHex: String): ByteArray {
        val header = "/key/swarm/psk/1.0.0/\n/base16/\n"
        return (header + pskHex + "\n").toByteArray(Charsets.UTF_8)
    }

    /**
     * Derive a 4-digit PIN from the PSK for visual confirmation.
     */
    fun derivePinFromPsk(pskBytes: ByteArray): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(pskBytes)
        val value = ((digest[0].toInt() and 0xFF) shl 24) or
            ((digest[1].toInt() and 0xFF) shl 16) or
            ((digest[2].toInt() and 0xFF) shl 8) or
            (digest[3].toInt() and 0xFF)
        val pin = (value.toLong() and 0xFFFFFFFFL) % 10000
        return pin.toString().padStart(4, '0')
    }

    /**
     * HMAC-SHA256 for PSK-based authentication challenge.
     */
    fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    /**
     * Generate a cryptographically random 32-byte nonce.
     */
    fun generateNonce(): ByteArray {
        val nonce = ByteArray(32)
        secureRandom.nextBytes(nonce)
        return nonce
    }

    /**
     * Compute the PSK auth challenge HMAC with nonces for replay protection.
     * Format: HMAC-SHA256(psk, nonceOurs || nonceTheirs || "ourId||theirId")
     */
    fun authChallengeWithNonce(
        pskBytes: ByteArray,
        nonceOurs: ByteArray,
        nonceTheirs: ByteArray,
        ourId: String,
        theirId: String,
    ): ByteArray {
        val peerData = "$ourId||$theirId".toByteArray(Charsets.UTF_8)
        val data = ByteArray(nonceOurs.size + nonceTheirs.size + peerData.size)
        System.arraycopy(nonceOurs, 0, data, 0, nonceOurs.size)
        System.arraycopy(nonceTheirs, 0, data, nonceOurs.size, nonceTheirs.size)
        System.arraycopy(peerData, 0, data, nonceOurs.size + nonceTheirs.size, peerData.size)
        return hmacSha256(pskBytes, data)
    }

    /**
     * Derive a private DHT namespace key from the PSK.
     * Only nodes with the same PSK can compute the same key.
     */
    fun dhtNamespaceKey(pskBytes: ByteArray, peerId: String): ByteArray {
        return hmacSha256(pskBytes, "dht-namespace:$peerId".toByteArray(Charsets.UTF_8))
    }

    /**
     * Constant-time comparison to prevent timing attacks.
     */
    fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
        if (a.size != b.size) return false
        var result = 0
        for (i in a.indices) {
            result = result or (a[i].toInt() xor b[i].toInt())
        }
        return result == 0
    }
}
