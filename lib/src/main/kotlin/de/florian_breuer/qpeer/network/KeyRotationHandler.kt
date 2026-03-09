package de.florian_breuer.qpeer.network

import de.florian_breuer.qpeer.identity.SecureKeyStore
import de.florian_breuer.qpeer.util.CryptoUtils
import de.florian_breuer.qpeer.util.Logger
import io.libp2p.core.Stream
import io.libp2p.core.multistream.ProtocolBinding
import io.libp2p.core.multistream.StrictProtocolBinding
import io.libp2p.protocol.ProtocolHandler
import io.libp2p.protocol.ProtocolMessageHandler
import io.netty.buffer.ByteBuf
import io.netty.buffer.Unpooled
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture

/**
 * Protocol handler for /qpeer/key-rotate/1.0.0
 *
 * Handles the responder side: receives a new long-term PSK from the desktop,
 * persists it, clears the pairing PSK, and sends an acknowledgment.
 */
internal class KeyRotationHandler(
    private val secureKeyStore: SecureKeyStore,
    private val onKeyRotated: (ByteArray) -> Unit,
) {

    fun createBinding(): ProtocolBinding<KeyRotationController> {
        return KeyRotationBinding(this)
    }

    internal fun handleRotation(newPskHex: String, remotePeerId: String): Boolean {
        return try {
            val newPsk = CryptoUtils.hexToPsk(newPskHex)
            secureKeyStore.saveLongTermPsk(newPsk)
            secureKeyStore.clearPairingPsk()
            Logger.i("Key rotation complete — long-term PSK stored, pairing PSK cleared")
            onKeyRotated(newPsk)
            true
        } catch (e: Exception) {
            Logger.w("Key rotation failed", e)
            false
        }
    }
}

internal class KeyRotationBinding(
    handler: KeyRotationHandler,
) : StrictProtocolBinding<KeyRotationController>(
    KeyRotationProtocol.PROTOCOL_ID,
    KeyRotationProtocolImpl(handler),
)

internal class KeyRotationProtocolImpl(
    private val handler: KeyRotationHandler,
) : ProtocolHandler<KeyRotationController>(Long.MAX_VALUE, Long.MAX_VALUE) {

    override fun onStartInitiator(stream: Stream): CompletableFuture<KeyRotationController> {
        val controller = KeyRotationController(handler)
        stream.pushHandler(controller)
        return CompletableFuture.completedFuture(controller)
    }

    override fun onStartResponder(stream: Stream): CompletableFuture<KeyRotationController> {
        val controller = KeyRotationController(handler)
        stream.pushHandler(controller)
        return CompletableFuture.completedFuture(controller)
    }
}

/**
 * Controller for key rotation protocol.
 *
 * Receives a length-prefixed JSON message containing the new PSK hex,
 * persists it, and sends back a length-prefixed JSON ack.
 */
internal class KeyRotationController(
    private val handler: KeyRotationHandler,
) : ProtocolMessageHandler<ByteBuf> {

    private var stream: Stream? = null

    override fun onActivated(stream: Stream) {
        this.stream = stream
    }

    override fun onMessage(stream: Stream, msg: ByteBuf) {
        val remotePeerId = stream.remotePeerId().toBase58()

        // Read length-prefixed JSON frame
        while (msg.readableBytes() >= 4) {
            msg.markReaderIndex()
            val length = msg.readInt()
            if (length < 0 || length > 4 * 1024 * 1024) {
                Logger.w("KeyRotate: invalid frame length $length")
                return
            }
            if (msg.readableBytes() < length) {
                msg.resetReaderIndex()
                return
            }
            val data = ByteArray(length)
            msg.readBytes(data)

            try {
                val request = KeyRotationProtocol.decodeRequest(data)
                val ok = handler.handleRotation(request.key, remotePeerId)

                // Send ack
                val ackBytes = KeyRotationProtocol.encodeAck(ok)
                val buf = Unpooled.buffer(4 + ackBytes.size)
                buf.writeInt(ackBytes.size)
                buf.writeBytes(ackBytes)
                stream.writeAndFlush(buf)
            } catch (e: Exception) {
                Logger.w("KeyRotate: failed to process request from $remotePeerId", e)
                // Send negative ack
                val ackBytes = KeyRotationProtocol.encodeAck(false)
                val buf = Unpooled.buffer(4 + ackBytes.size)
                buf.writeInt(ackBytes.size)
                buf.writeBytes(ackBytes)
                stream.writeAndFlush(buf)
            }
        }
    }

    override fun onClosed(stream: Stream) {
        this.stream = null
    }

    override fun onException(cause: Throwable?) {
        Logger.w("KeyRotate stream error", cause)
    }
}
