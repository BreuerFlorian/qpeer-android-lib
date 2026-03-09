package de.florian_breuer.qpeer.pairing

import de.florian_breuer.qpeer.api.QPeerException
import de.florian_breuer.qpeer.util.Logger
import kotlinx.serialization.json.Json

/**
 * Parses and validates QR code payloads scanned from the camera.
 */
internal object QrCodeParser {

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Parse and validate a raw QR code string.
     *
     * @throws QPeerException.QrInvalid if the JSON is malformed or fields are missing
     * @throws QPeerException.QrExpired if the QR code has expired
     * @throws QPeerException.QrVersionUnsupported if the version is not supported
     */
    fun parse(rawValue: String): PairingPayload {
        val payload = try {
            json.decodeFromString<PairingPayload>(rawValue)
        } catch (e: Exception) {
            Logger.w("Failed to parse QR payload", e)
            throw QPeerException.QrInvalid("Malformed QR code data: ${e.message}")
        }

        validate(payload)
        return payload
    }

    private fun validate(payload: PairingPayload) {
        if (payload.version != 2) {
            throw QPeerException.QrVersionUnsupported(payload.version)
        }

        if (payload.pskHex.length != 64) {
            throw QPeerException.QrInvalid("PSK must be exactly 64 hex characters, got ${payload.pskHex.length}")
        }

        if (!payload.pskHex.all { it in '0'..'9' || it in 'a'..'f' }) {
            throw QPeerException.QrInvalid("PSK must be lowercase hex characters only")
        }

        if (payload.expiry <= System.currentTimeMillis()) {
            throw QPeerException.QrExpired()
        }

        for (addr in payload.bootstrap) {
            if (!addr.contains("/p2p/")) {
                throw QPeerException.QrInvalid("Bootstrap address missing /p2p/ component: $addr")
            }
        }
    }
}
