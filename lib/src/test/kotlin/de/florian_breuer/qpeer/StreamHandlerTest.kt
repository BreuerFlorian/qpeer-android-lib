package de.florian_breuer.qpeer

import de.florian_breuer.qpeer.network.StreamHandler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StreamHandlerTest {

    @Test
    fun `PROTOCOL_ID is correct`() {
        assertEquals("/qpeer/msg/1.0.0", StreamHandler.PROTOCOL_ID)
    }

    @Test
    fun `MAX_MESSAGE_SIZE is 4 MB`() {
        assertEquals(4 * 1024 * 1024, StreamHandler.MAX_MESSAGE_SIZE)
    }

    @Test
    fun `onMessageReceived emits to incomingMessages flow`() = runTest {
        val handler = StreamHandler(this)
        val data = "hello".toByteArray()

        var receivedPeerId: String? = null
        var receivedData: ByteArray? = null

        val job = launch {
            val msg = handler.incomingMessages.first()
            receivedPeerId = msg.fromPeerId
            receivedData = msg.data
        }

        handler.onMessageReceived("peer1", data)
        runCurrent()
        job.cancel()

        assertEquals("peer1", receivedPeerId)
        assertArrayEquals(data, receivedData)
    }

    @Test
    fun `multiple messages are emitted in order`() = runTest {
        val handler = StreamHandler(this)
        val messages = mutableListOf<String>()

        val job = launch {
            handler.incomingMessages.collect { msg ->
                messages.add(String(msg.data))
                if (messages.size == 3) return@collect
            }
        }

        handler.onMessageReceived("peer1", "msg1".toByteArray())
        handler.onMessageReceived("peer1", "msg2".toByteArray())
        handler.onMessageReceived("peer2", "msg3".toByteArray())
        runCurrent()
        job.cancel()

        assertEquals(listOf("msg1", "msg2", "msg3"), messages)
    }

    @Test
    fun `createBinding returns non-null`() = runTest {
        val handler = StreamHandler(this)
        val binding = handler.createBinding()
        assertNotNull(binding)
    }
}
