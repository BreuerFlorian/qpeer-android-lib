package de.florian_breuer.qpeer.identity

import de.florian_breuer.qpeer.util.Logger
import io.libp2p.core.PeerId
import io.libp2p.core.crypto.KeyType
import io.libp2p.core.crypto.PrivKey
import io.libp2p.core.crypto.PubKey
import io.libp2p.core.crypto.generateKeyPair
import io.libp2p.core.crypto.marshalPrivateKey
import io.libp2p.core.crypto.unmarshalPrivateKey

/**
 * Manages the node's libp2p identity (Ed25519 keypair).
 * Generates a new identity on first run and persists it securely.
 */
internal class IdentityManager(private val keyStore: SecureKeyStore) {

    private var _privKey: PrivKey? = null
    private var _pubKey: PubKey? = null

    val privKey: PrivKey
        get() = _privKey ?: error("IdentityManager not initialized. Call loadOrCreate() first.")

    val pubKey: PubKey
        get() = _pubKey ?: error("IdentityManager not initialized. Call loadOrCreate() first.")

    val peerId: PeerId
        get() = PeerId.fromPubKey(pubKey)

    val peerIdString: String
        get() = peerId.toBase58()

    fun loadOrCreate(): PrivKey {
        val existing = keyStore.loadPrivateKey()
        if (existing != null) {
            return try {
                val pk = unmarshalPrivateKey(existing)
                _privKey = pk
                _pubKey = pk.publicKey()
                Logger.i("Loaded existing identity: ${peerId.toBase58()}")
                pk
            } catch (e: Exception) {
                Logger.w("Failed to load existing identity, generating new one", e)
                generateNew()
            }
        }
        return generateNew()
    }

    private fun generateNew(): PrivKey {
        val (priv, pub) = generateKeyPair(KeyType.ED25519)
        val serialized = marshalPrivateKey(priv)
        keyStore.savePrivateKey(serialized)
        _privKey = priv
        _pubKey = pub
        Logger.i("Generated new identity: ${PeerId.fromPubKey(pub).toBase58()}")
        return priv
    }
}
