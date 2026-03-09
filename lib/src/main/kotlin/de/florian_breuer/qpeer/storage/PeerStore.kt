package de.florian_breuer.qpeer.storage

import de.florian_breuer.qpeer.api.PeerInfo
import de.florian_breuer.qpeer.identity.SecureKeyStore
import de.florian_breuer.qpeer.util.Logger
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Persists known peer information in encrypted storage.
 */
internal class PeerStore(private val keyStore: SecureKeyStore) {

    private val json = Json { ignoreUnknownKeys = true }
    private val peers = mutableMapOf<String, StoredPeer>()

    init {
        load()
    }

    fun addPeer(peerId: String, addresses: List<String> = emptyList()) {
        val now = System.currentTimeMillis()
        val existing = peers[peerId]
        peers[peerId] = StoredPeer(
            peerId = peerId,
            addresses = addresses.ifEmpty { existing?.addresses ?: emptyList() },
            firstSeen = existing?.firstSeen ?: now,
            lastSeen = now,
        )
        save()
        Logger.d("Stored peer: $peerId")
    }

    fun updateAddresses(peerId: String, addresses: List<String>) {
        val existing = peers[peerId] ?: return
        peers[peerId] = existing.copy(
            addresses = addresses,
            lastSeen = System.currentTimeMillis(),
        )
        save()
    }

    fun updateLastSeen(peerId: String) {
        val existing = peers[peerId] ?: return
        peers[peerId] = existing.copy(lastSeen = System.currentTimeMillis())
        save()
    }

    fun removePeer(peerId: String) {
        peers.remove(peerId)
        save()
        Logger.d("Removed peer: $peerId")
    }

    fun getPeer(peerId: String): PeerInfo? = peers[peerId]?.toPeerInfo()

    fun getAllPeers(): List<PeerInfo> = peers.values.map { it.toPeerInfo() }

    fun hasPeer(peerId: String): Boolean = peers.containsKey(peerId)

    fun getAddresses(peerId: String): List<String> =
        peers[peerId]?.addresses ?: emptyList()

    private fun load() {
        val data = keyStore.loadString(KEY_PEERS) ?: return
        try {
            val stored = json.decodeFromString<List<StoredPeer>>(data)
            peers.clear()
            stored.forEach { peers[it.peerId] = it }
        } catch (e: Exception) {
            Logger.w("Failed to load peer store", e)
        }
    }

    private fun save() {
        val data = json.encodeToString(peers.values.toList())
        keyStore.saveString(KEY_PEERS, data)
    }

    @Serializable
    private data class StoredPeer(
        val peerId: String,
        val addresses: List<String> = emptyList(),
        val firstSeen: Long = 0L,
        val lastSeen: Long = 0L,
    ) {
        fun toPeerInfo() = PeerInfo(
            peerId = peerId,
            addresses = addresses,
            connectedAt = firstSeen,
            lastSeen = lastSeen,
        )
    }

    companion object {
        private const val KEY_PEERS = "known_peers"
    }
}
