package de.florian_breuer.qpeer.api

data class PeerInfo(
    val peerId: String,
    val addresses: List<String>,
    val connectedAt: Long = 0L,
    val lastSeen: Long = 0L,
)
