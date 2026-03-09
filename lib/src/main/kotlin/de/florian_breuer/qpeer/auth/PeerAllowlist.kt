package de.florian_breuer.qpeer.auth

import de.florian_breuer.qpeer.identity.SecureKeyStore
import de.florian_breuer.qpeer.util.Logger

/**
 * Maintains an allowlist of trusted PeerIDs.
 * Only peers in the allowlist can communicate with this node.
 * On first connection, the remote peer is automatically trusted and added.
 */
internal class PeerAllowlist(private val keyStore: SecureKeyStore) {

    private val allowed = mutableSetOf<String>()

    init {
        load()
    }

    val isEmpty: Boolean get() = allowed.isEmpty()

    fun isAllowed(peerId: String): Boolean = allowed.contains(peerId)

    fun add(peerId: String) {
        if (allowed.add(peerId)) {
            save()
            Logger.i("Added peer to allowlist: $peerId")
        }
    }

    fun remove(peerId: String) {
        if (allowed.remove(peerId)) {
            save()
            Logger.i("Removed peer from allowlist: $peerId")
        }
    }

    fun getAll(): Set<String> = allowed.toSet()

    fun clear() {
        allowed.clear()
        save()
    }

    fun replace(oldPeerId: String, newPeerId: String) {
        allowed.remove(oldPeerId)
        allowed.add(newPeerId)
        save()
        Logger.i("Replaced peer $oldPeerId with $newPeerId in allowlist")
    }

    private fun load() {
        allowed.clear()
        allowed.addAll(keyStore.loadStringSet(KEY_ALLOWLIST))
    }

    private fun save() {
        keyStore.saveStringSet(KEY_ALLOWLIST, allowed)
    }

    companion object {
        private const val KEY_ALLOWLIST = "peer_allowlist"
    }
}
