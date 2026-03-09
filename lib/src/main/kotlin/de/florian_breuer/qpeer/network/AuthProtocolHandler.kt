package de.florian_breuer.qpeer.network

import de.florian_breuer.qpeer.auth.PskAuthProtocol
import de.florian_breuer.qpeer.util.Logger
import io.libp2p.core.Stream
import io.libp2p.core.multistream.ProtocolBinding
import io.libp2p.core.multistream.StrictProtocolBinding
import io.libp2p.protocol.ProtocolHandler
import io.libp2p.protocol.ProtocolMessageHandler
import io.netty.buffer.ByteBuf
import io.netty.buffer.Unpooled
import java.util.concurrent.CompletableFuture

/**
 * Protocol handler for /qpeer/auth/1.0.0
 *
 * Handles the responder side of the nonce-based PSK authentication protocol.
 * The desktop (initiator) opens this stream and the Android device (responder)
 * proves PSK knowledge via HMAC challenge-response with random nonces.
 *
 * All messages are raw fixed-size bytes (no length prefix) because jvm-libp2p's
 * multistream-select varint decoder would consume a big-endian length prefix.
 */
internal class AuthProtocolHandler(
    internal val pskProvider: () -> ByteArray?,
    internal val localPeerIdProvider: () -> String,
    internal val onAuthSuccess: (String) -> Unit,
    internal val onAuthFailure: (String, String) -> Unit,
) {

    fun createBinding(): ProtocolBinding<AuthController> {
        return AuthBinding(this)
    }
}

internal class AuthBinding(
    private val handler: AuthProtocolHandler,
) : StrictProtocolBinding<AuthController>(
    PskAuthProtocol.PROTOCOL_ID,
    AuthProtocol(handler),
)

internal class AuthProtocol(
    private val handler: AuthProtocolHandler,
) : ProtocolHandler<AuthController>(Long.MAX_VALUE, Long.MAX_VALUE) {

    override fun initProtocolStream(stream: Stream) {
        Logger.d("Auth: initProtocolStream called, isInitiator=${stream.isInitiator}")
    }

    override fun onStartInitiator(stream: Stream): CompletableFuture<AuthController> {
        Logger.d("Auth: onStartInitiator called")
        val controller = AuthController(handler, isInitiator = true)
        stream.pushHandler(controller)
        return CompletableFuture.completedFuture(controller)
    }

    override fun onStartResponder(stream: Stream): CompletableFuture<AuthController> {
        Logger.d("Auth: onStartResponder called")
        val controller = AuthController(handler, isInitiator = false)
        stream.pushHandler(controller)
        return CompletableFuture.completedFuture(controller)
    }
}

/**
 * Controller that implements the nonce-based auth state machine.
 *
 * All messages are raw fixed-size bytes — no length-prefix framing.
 * Data may arrive in arbitrary chunks via Netty, so we accumulate
 * bytes in a buffer until we have enough for the current state.
 *
 * As responder (Android):
 * - State 0: Accumulate 32 bytes → initiator's nonce, then send nonce + HMAC
 * - State 1: Accumulate 32 bytes → initiator's HMAC, verify
 */
internal class AuthController(
    private val handler: AuthProtocolHandler,
    private val isInitiator: Boolean,
) : ProtocolMessageHandler<ByteBuf> {

    companion object {
        private const val NONCE_SIZE = 32
        private const val HMAC_SIZE = 32
    }

    private var state = 0
    private var initiatorNonce: ByteArray? = null
    private var responderNonce: ByteArray? = null
    private val accumulator = Unpooled.buffer(256)

    override fun onActivated(stream: Stream) {
        Logger.d("Auth: stream activated, isInitiator=$isInitiator")
    }

    override fun onMessage(stream: Stream, msg: ByteBuf) {
        try {
            val remotePeerId = stream.remotePeerId().toBase58()
            val localPeerId = handler.localPeerIdProvider()
            Logger.d("Auth: onMessage state=$state incoming=${msg.readableBytes()} buffered=${accumulator.readableBytes()} from=$remotePeerId")

            // Accumulate incoming bytes
            accumulator.writeBytes(msg)

            if (isInitiator) {
                Logger.w("Auth: initiator mode not expected on Android")
                return
            }

            // Process accumulated data based on current state
            processAccumulated(stream, remotePeerId, localPeerId)
        } catch (e: Exception) {
            Logger.w("Auth: exception in onMessage", e)
            try {
                val remotePeerId = stream.remotePeerId().toBase58()
                handler.onAuthFailure(remotePeerId, "exception: ${e.message}")
            } catch (_: Exception) {}
            stream.close()
        }
    }

    private fun processAccumulated(stream: Stream, remotePeerId: String, localPeerId: String) {
        when (state) {
            0 -> {
                // Need 32 bytes for initiator's nonce
                if (accumulator.readableBytes() < NONCE_SIZE) {
                    Logger.d("Auth: state 0 — need $NONCE_SIZE bytes, have ${accumulator.readableBytes()}, waiting...")
                    return
                }
                val nonce = ByteArray(NONCE_SIZE)
                accumulator.readBytes(nonce)

                Logger.d("Auth: state 0 — received nonce (${nonce.size} bytes)")
                handleNonceReceived(stream, nonce, remotePeerId, localPeerId)
            }
            1 -> {
                // Need 32 bytes for initiator's HMAC
                if (accumulator.readableBytes() < HMAC_SIZE) {
                    Logger.d("Auth: state 1 — need $HMAC_SIZE bytes, have ${accumulator.readableBytes()}, waiting...")
                    return
                }
                val hmac = ByteArray(HMAC_SIZE)
                accumulator.readBytes(hmac)

                Logger.d("Auth: state 1 — received HMAC (${hmac.size} bytes)")
                handleHmacReceived(stream, hmac, remotePeerId, localPeerId)
            }
            else -> {
                Logger.w("Auth: unexpected data in state $state from $remotePeerId")
            }
        }
    }

    private fun handleNonceReceived(stream: Stream, nonce: ByteArray, remotePeerId: String, localPeerId: String) {
        val psk = handler.pskProvider() ?: run {
            Logger.w("Auth: no PSK available")
            handler.onAuthFailure(remotePeerId, "no PSK")
            stream.close()
            return
        }

        if (!PskAuthProtocol.validateNonce(nonce)) {
            Logger.w("Auth: invalid nonce from $remotePeerId (size=${nonce.size})")
            handler.onAuthFailure(remotePeerId, "invalid nonce")
            stream.close()
            return
        }

        initiatorNonce = nonce
        responderNonce = PskAuthProtocol.generateNonce()

        // Compute our HMAC: HMAC(PSK, ourNonce || theirNonce || ourId || theirId)
        Logger.d("Auth: computing HMAC with localId=$localPeerId remoteId=$remotePeerId")
        val ourHmac = PskAuthProtocol.computeChallengeWithNonce(
            psk, responderNonce!!, initiatorNonce!!, localPeerId, remotePeerId
        )

        // Send raw nonce (32 bytes) + raw HMAC (32 bytes)
        val combined = Unpooled.buffer(NONCE_SIZE + HMAC_SIZE)
        combined.writeBytes(responderNonce!!)
        combined.writeBytes(ourHmac)
        Logger.d("Auth: sending nonce+HMAC response (${combined.readableBytes()} bytes)")
        stream.writeAndFlush(combined)

        state = 1
        Logger.d("Auth: state → 1, waiting for initiator's HMAC")
    }

    private fun handleHmacReceived(stream: Stream, hmac: ByteArray, remotePeerId: String, localPeerId: String) {
        val psk = handler.pskProvider() ?: run {
            Logger.w("Auth: no PSK available for HMAC verification")
            handler.onAuthFailure(remotePeerId, "no PSK")
            stream.close()
            return
        }

        val expectedHmac = PskAuthProtocol.computeChallengeWithNonce(
            psk, initiatorNonce!!, responderNonce!!, remotePeerId, localPeerId
        )
        if (!PskAuthProtocol.verifyChallenge(hmac, expectedHmac)) {
            Logger.w("Auth: HMAC verification failed for $remotePeerId")
            handler.onAuthFailure(remotePeerId, "HMAC mismatch")
            stream.close()
            return
        }

        Logger.i("Auth: PSK authentication succeeded with $remotePeerId")
        handler.onAuthSuccess(remotePeerId)
        state = 2
    }

    override fun onClosed(stream: Stream) {
        Logger.d("Auth: stream closed, state=$state")
        accumulator.release()
    }

    override fun onException(cause: Throwable?) {
        Logger.w("Auth stream error", cause)
    }
}
