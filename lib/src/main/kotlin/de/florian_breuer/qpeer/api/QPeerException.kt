package de.florian_breuer.qpeer.api

sealed class QPeerException(message: String, cause: Throwable? = null) : Exception(message, cause) {

    // Pairing errors
    class QrExpired : QPeerException("QR code has expired. Please generate a new one.")
    class QrInvalid(detail: String) : QPeerException("Invalid QR code: $detail")
    class QrVersionUnsupported(version: Int) : QPeerException("Unsupported QR version: $version. App update may be required.")
    class PskRejected : QPeerException("PSK mismatch. Pairing failed — please try again.")

    // Connection errors
    class PeerNotFoundLocal : QPeerException("Peer not found on local network via mDNS.")
    class PeerNotFoundDht : QPeerException("Peer not found via DHT lookup.")
    class BootstrapUnreachable : QPeerException("All bootstrap nodes are unreachable.")
    class PeerRejected(peerId: String) : QPeerException("Peer $peerId is not in the allowlist.")
    class ConnectionLost(cause: Throwable? = null) : QPeerException("Connection lost.", cause)
    class HolePunchFailed : QPeerException("Hole-punch failed; falling back to relay.")
    class RelayFull : QPeerException("Circuit relay has no available slots.")

    // General
    class NotStarted : QPeerException("QPeer node is not started. Call start() first.")
    class AlreadyStarted : QPeerException("QPeer node is already started.")
    class InternalError(detail: String, cause: Throwable? = null) : QPeerException(detail, cause)
}
