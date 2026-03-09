package de.florian_breuer.qpeer.pairing

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * QR code payload for device pairing.
 *
 * v2 format:
 * ```json
 * {
 *   "v": 2,
 *   "psk": "<64-char hex>",
 *   "expiry": 1741532400000,
 *   "bootstrap": ["/ip4/1.2.3.4/tcp/4001/p2p/12D3KooW..."],
 *   "relay": "/ip4/5.6.7.8/tcp/4002/p2p/12D3KooWRelay...",
 *   "desktop": "/ip4/203.0.113.5/tcp/4001/p2p/12D3KooWDesktop..."
 * }
 * ```
 */
@Serializable
data class PairingPayload(
    @SerialName("v") val version: Int = 2,
    @SerialName("psk") val pskHex: String,
    @SerialName("expiry") val expiry: Long,
    @SerialName("bootstrap") val bootstrap: List<String> = emptyList(),
    @SerialName("relay") val relay: String? = null,
    @SerialName("desktop") val desktop: String? = null,
)
