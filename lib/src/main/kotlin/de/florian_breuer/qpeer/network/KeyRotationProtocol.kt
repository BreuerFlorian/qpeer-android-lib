package de.florian_breuer.qpeer.network

import de.florian_breuer.qpeer.identity.SecureKeyStore
import de.florian_breuer.qpeer.util.CryptoUtils
import de.florian_breuer.qpeer.util.Logger
import io.libp2p.core.Host
import io.libp2p.core.PeerId
import io.libp2p.core.Stream
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Long-term key rotation protocol: /qpeer/key-rotate/1.0.0
 *
 * After initial pairing, the desktop sends a new long-term PSK to replace
 * the QR-derived pairing key. The Android device acknowledges and both
 * devices use the new key for future sessions.
 */
internal object KeyRotationProtocol {

    const val PROTOCOL_ID = "/qpeer/key-rotate/1.0.0"

    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    data class KeyRotateRequest(val key: String)

    @Serializable
    data class KeyRotateAck(val ok: Boolean)

    /**
     * Generate a new long-term PSK and return its hex representation.
     */
    fun generateLongTermKey(): Pair<ByteArray, String> {
        val key = CryptoUtils.generatePsk()
        return key to CryptoUtils.pskToHex(key)
    }

    fun encodeRequest(keyHex: String): ByteArray {
        return json.encodeToString(KeyRotateRequest(keyHex)).toByteArray(Charsets.UTF_8)
    }

    fun decodeRequest(data: ByteArray): KeyRotateRequest {
        return json.decodeFromString(String(data, Charsets.UTF_8))
    }

    fun encodeAck(ok: Boolean): ByteArray {
        return json.encodeToString(KeyRotateAck(ok)).toByteArray(Charsets.UTF_8)
    }

    fun decodeAck(data: ByteArray): KeyRotateAck {
        return json.decodeFromString(String(data, Charsets.UTF_8))
    }
}
