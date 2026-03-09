package de.florian_breuer.qpeer.network

import de.florian_breuer.qpeer.api.IncomingMessage
import de.florian_breuer.qpeer.util.Logger
import io.libp2p.core.Host
import io.libp2p.core.PeerId
import io.libp2p.core.Stream
import io.libp2p.core.multistream.ProtocolBinding
import io.libp2p.core.multistream.StrictProtocolBinding
import io.libp2p.protocol.ProtocolHandler
import io.libp2p.protocol.ProtocolMessageHandler
import io.netty.buffer.ByteBuf
import io.netty.buffer.Unpooled
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import java.util.concurrent.CompletableFuture

/**
 * Handles the application messaging protocol: /qpeer/msg/1.0.0
 *
 * Messages are length-prefixed binary frames:
 * [4 bytes: length (big-endian int)] [N bytes: payload]
 */
internal class StreamHandler(
    private val scope: CoroutineScope,
) {

    companion object {
        const val PROTOCOL_ID = "/qpeer/msg/1.0.0"
        const val MAX_MESSAGE_SIZE = 4 * 1024 * 1024 // 4 MB
    }

    private val _incomingMessages = MutableSharedFlow<IncomingMessage>(extraBufferCapacity = 64)
    val incomingMessages: SharedFlow<IncomingMessage> = _incomingMessages.asSharedFlow()

    /**
     * Send a message to a connected peer.
     */
    fun send(host: Host, peerId: PeerId, data: ByteArray): CompletableFuture<Unit> {
        val streamPromise = host.newStream<MessageController>(
            listOf(PROTOCOL_ID),
            peerId,
        )
        return streamPromise.controller.thenCompose { controller ->
            controller.send(data)
        }
    }

    /**
     * Create a protocol binding for registration with the Host.
     */
    fun createBinding(): ProtocolBinding<MessageController> {
        return MessageBinding(this)
    }

    internal fun onMessageReceived(fromPeerId: String, data: ByteArray) {
        scope.launch {
            _incomingMessages.emit(IncomingMessage(fromPeerId, data))
        }
    }
}

/**
 * Protocol binding using StrictProtocolBinding.
 */
internal class MessageBinding(
    streamHandler: StreamHandler,
) : StrictProtocolBinding<MessageController>(
    StreamHandler.PROTOCOL_ID,
    MessageProtocol(streamHandler),
)

/**
 * Protocol handler that creates MessageController for each new stream.
 */
internal class MessageProtocol(
    private val streamHandler: StreamHandler,
) : ProtocolHandler<MessageController>(Long.MAX_VALUE, Long.MAX_VALUE) {

    override fun onStartInitiator(stream: Stream): CompletableFuture<MessageController> {
        val controller = MessageController(streamHandler)
        stream.pushHandler(controller)
        return CompletableFuture.completedFuture(controller)
    }

    override fun onStartResponder(stream: Stream): CompletableFuture<MessageController> {
        val controller = MessageController(streamHandler)
        stream.pushHandler(controller)
        return CompletableFuture.completedFuture(controller)
    }
}

/**
 * Handles incoming and outgoing messages on a stream.
 */
internal class MessageController(
    private val streamHandler: StreamHandler,
) : ProtocolMessageHandler<ByteBuf> {

    private val streamFuture = CompletableFuture<Stream>()

    override fun onActivated(stream: Stream) {
        streamFuture.complete(stream)
    }

    override fun onMessage(stream: Stream, msg: ByteBuf) {
        val peerId = stream.remotePeerId().toBase58()

        // Read length-prefixed frames from the ByteBuf
        while (msg.readableBytes() >= 4) {
            msg.markReaderIndex()
            val length = msg.readInt()

            if (length < 0 || length > StreamHandler.MAX_MESSAGE_SIZE) {
                Logger.w("Invalid message length: $length")
                return
            }

            if (msg.readableBytes() < length) {
                msg.resetReaderIndex()
                return
            }

            val data = ByteArray(length)
            msg.readBytes(data)
            streamHandler.onMessageReceived(peerId, data)
        }
    }

    override fun onClosed(stream: Stream) {
        streamFuture.completeExceptionally(IllegalStateException("Stream closed"))
    }

    override fun onException(cause: Throwable?) {
        Logger.w("Stream error", cause)
        streamFuture.completeExceptionally(cause ?: RuntimeException("Stream error"))
    }

    fun send(data: ByteArray): CompletableFuture<Unit> {
        return streamFuture.thenCompose { s ->
            val buf = Unpooled.buffer(4 + data.size)
            buf.writeInt(data.size)
            buf.writeBytes(data)
            s.writeAndFlush(buf)
            CompletableFuture.completedFuture(Unit)
        }
    }
}
