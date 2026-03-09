package de.florian_breuer.qpeer

import de.florian_breuer.qpeer.api.IncomingMessage
import org.junit.Assert.*
import org.junit.Test

class IncomingMessageTest {

    @Test
    fun `equals returns true for identical data`() {
        val ts = System.currentTimeMillis()
        val msg1 = IncomingMessage("peer1", byteArrayOf(1, 2, 3), ts)
        val msg2 = IncomingMessage("peer1", byteArrayOf(1, 2, 3), ts)
        assertEquals(msg1, msg2)
    }

    @Test
    fun `equals returns false for different data`() {
        val ts = System.currentTimeMillis()
        val msg1 = IncomingMessage("peer1", byteArrayOf(1, 2, 3), ts)
        val msg2 = IncomingMessage("peer1", byteArrayOf(4, 5, 6), ts)
        assertNotEquals(msg1, msg2)
    }

    @Test
    fun `equals returns false for different peerId`() {
        val ts = System.currentTimeMillis()
        val data = byteArrayOf(1, 2, 3)
        val msg1 = IncomingMessage("peer1", data, ts)
        val msg2 = IncomingMessage("peer2", data, ts)
        assertNotEquals(msg1, msg2)
    }

    @Test
    fun `equals returns false for different timestamp`() {
        val data = byteArrayOf(1, 2, 3)
        val msg1 = IncomingMessage("peer1", data, 1000L)
        val msg2 = IncomingMessage("peer1", data, 2000L)
        assertNotEquals(msg1, msg2)
    }

    @Test
    fun `hashCode is consistent for equal messages`() {
        val ts = System.currentTimeMillis()
        val msg1 = IncomingMessage("peer1", byteArrayOf(1, 2, 3), ts)
        val msg2 = IncomingMessage("peer1", byteArrayOf(1, 2, 3), ts)
        assertEquals(msg1.hashCode(), msg2.hashCode())
    }

    @Test
    fun `equals returns false for non-IncomingMessage`() {
        val msg = IncomingMessage("peer1", byteArrayOf(1, 2, 3))
        assertNotEquals(msg, "not a message")
    }

    @Test
    fun `equals returns true for same instance`() {
        val msg = IncomingMessage("peer1", byteArrayOf(1, 2, 3))
        assertEquals(msg, msg)
    }

    @Test
    fun `default receivedAt is close to current time`() {
        val before = System.currentTimeMillis()
        val msg = IncomingMessage("peer1", byteArrayOf(1))
        val after = System.currentTimeMillis()
        assertTrue(msg.receivedAt in before..after)
    }
}
