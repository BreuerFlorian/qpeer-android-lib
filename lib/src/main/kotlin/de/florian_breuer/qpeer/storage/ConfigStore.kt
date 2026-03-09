package de.florian_breuer.qpeer.storage

import de.florian_breuer.qpeer.identity.SecureKeyStore

/**
 * Persists configuration values such as bootstrap addresses and relay addrs.
 */
internal class ConfigStore(private val keyStore: SecureKeyStore) {

    fun saveBootstrapAddrs(addrs: List<String>) {
        keyStore.saveStringSet(KEY_BOOTSTRAP, addrs.toSet())
    }

    fun loadBootstrapAddrs(): List<String> =
        keyStore.loadStringSet(KEY_BOOTSTRAP).toList()

    fun saveRelayAddr(addr: String) {
        keyStore.saveString(KEY_RELAY, addr)
    }

    fun loadRelayAddr(): String? = keyStore.loadString(KEY_RELAY)

    fun saveDesktopPeerId(peerId: String) {
        keyStore.saveString(KEY_DESKTOP_PEER_ID, peerId)
    }

    fun loadDesktopPeerId(): String? = keyStore.loadString(KEY_DESKTOP_PEER_ID)

    fun saveDesktopAddr(addr: String) {
        keyStore.saveString(KEY_DESKTOP_ADDR, addr)
    }

    fun loadDesktopAddr(): String? = keyStore.loadString(KEY_DESKTOP_ADDR)

    companion object {
        private const val KEY_BOOTSTRAP = "bootstrap_addrs"
        private const val KEY_RELAY = "relay_addr"
        private const val KEY_DESKTOP_PEER_ID = "desktop_peer_id"
        private const val KEY_DESKTOP_ADDR = "desktop_addr"
    }
}
