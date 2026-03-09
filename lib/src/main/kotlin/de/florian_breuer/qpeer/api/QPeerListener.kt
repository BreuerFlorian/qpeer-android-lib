package de.florian_breuer.qpeer.api

interface QPeerListener {
    fun onStateChanged(state: QPeerState) {}
    fun onPeerConnected(peer: PeerInfo) {}
    fun onPeerDisconnected(peer: PeerInfo) {}
    fun onMessageReceived(message: IncomingMessage) {}
    fun onPairingCodeAvailable(pin: String) {}
    fun onError(error: QPeerException) {}
}
