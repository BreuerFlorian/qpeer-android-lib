package de.florian_breuer.qpeer.identity

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import de.florian_breuer.qpeer.util.CryptoUtils
import de.florian_breuer.qpeer.util.Logger

/**
 * Wraps Android Keystore to securely store Ed25519 private key bytes and PSK material.
 *
 * Android Keystore does not support Ed25519 directly, so we store the raw key bytes
 * encrypted via AES-256-GCM using a master key that lives in hardware-backed Keystore.
 */
internal class SecureKeyStore(context: Context) {

    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .setRequestStrongBoxBacked(true)
        .build()

    private val prefs = EncryptedSharedPreferences.create(
        context,
        "qpeer_secure_prefs",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    fun savePrivateKey(keyBytes: ByteArray) {
        prefs.edit()
            .putString(KEY_IDENTITY_PRIVATE, CryptoUtils.pskToHex(keyBytes))
            .apply()
        Logger.d("Identity private key saved to secure storage")
    }

    fun loadPrivateKey(): ByteArray? {
        val hex = prefs.getString(KEY_IDENTITY_PRIVATE, null) ?: return null
        return CryptoUtils.hexToBytes(hex)
    }

    fun savePsk(pskBytes: ByteArray) {
        prefs.edit()
            .putString(KEY_PSK, CryptoUtils.pskToHex(pskBytes))
            .apply()
    }

    fun loadPsk(): ByteArray? {
        val hex = prefs.getString(KEY_PSK, null) ?: return null
        return try {
            CryptoUtils.hexToPsk(hex)
        } catch (e: Exception) {
            Logger.w("Failed to load PSK", e)
            null
        }
    }

    fun saveLongTermPsk(pskBytes: ByteArray) {
        prefs.edit()
            .putString(KEY_LONG_TERM_PSK, CryptoUtils.pskToHex(pskBytes))
            .apply()
    }

    fun loadLongTermPsk(): ByteArray? {
        val hex = prefs.getString(KEY_LONG_TERM_PSK, null) ?: return null
        return try {
            CryptoUtils.hexToPsk(hex)
        } catch (e: Exception) {
            Logger.w("Failed to load long-term PSK", e)
            null
        }
    }

    fun clearPairingPsk() {
        prefs.edit().remove(KEY_PSK).apply()
    }

    fun saveString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    fun loadString(key: String): String? = prefs.getString(key, null)

    fun saveStringSet(key: String, values: Set<String>) {
        prefs.edit().putStringSet(key, values).apply()
    }

    fun loadStringSet(key: String): Set<String> =
        prefs.getStringSet(key, emptySet()) ?: emptySet()

    fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val KEY_IDENTITY_PRIVATE = "identity_private_key"
        private const val KEY_PSK = "pairing_psk"
        private const val KEY_LONG_TERM_PSK = "long_term_psk"
    }
}
