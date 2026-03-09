package de.florian_breuer.qpeer

import de.florian_breuer.qpeer.identity.SecureKeyStore
import de.florian_breuer.qpeer.network.KeyRotationHandler
import de.florian_breuer.qpeer.util.CryptoUtils
import io.mockk.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class KeyRotationHandlerTest {

    private lateinit var keyStore: SecureKeyStore
    private var rotatedPsk: ByteArray? = null

    @Before
    fun setup() {
        keyStore = mockk(relaxed = true)
        rotatedPsk = null
    }

    private fun createHandler() = KeyRotationHandler(
        secureKeyStore = keyStore,
        onKeyRotated = { psk -> rotatedPsk = psk },
    )

    @Test
    fun `handleRotation with valid hex saves long-term PSK`() {
        val handler = createHandler()
        val pskHex = CryptoUtils.pskToHex(CryptoUtils.generatePsk())

        val result = handler.handleRotation(pskHex, "remotePeer")

        assertTrue(result)
        verify { keyStore.saveLongTermPsk(any()) }
    }

    @Test
    fun `handleRotation clears pairing PSK`() {
        val handler = createHandler()
        val pskHex = CryptoUtils.pskToHex(CryptoUtils.generatePsk())

        handler.handleRotation(pskHex, "remotePeer")

        verify { keyStore.clearPairingPsk() }
    }

    @Test
    fun `handleRotation invokes onKeyRotated callback`() {
        val handler = createHandler()
        val psk = CryptoUtils.generatePsk()
        val pskHex = CryptoUtils.pskToHex(psk)

        handler.handleRotation(pskHex, "remotePeer")

        assertNotNull(rotatedPsk)
        assertArrayEquals(psk, rotatedPsk)
    }

    @Test
    fun `handleRotation with invalid hex returns false`() {
        val handler = createHandler()

        val result = handler.handleRotation("not-valid-hex", "remotePeer")

        assertFalse(result)
        assertNull(rotatedPsk)
    }

    @Test
    fun `handleRotation with wrong length hex returns false`() {
        val handler = createHandler()

        val result = handler.handleRotation("abcd", "remotePeer")

        assertFalse(result)
    }

    @Test
    fun `createBinding returns non-null binding`() {
        val handler = createHandler()
        val binding = handler.createBinding()
        assertNotNull(binding)
    }
}
