package de.florian_breuer.qpeer

import de.florian_breuer.qpeer.api.QPeerException
import org.junit.Assert.*
import org.junit.Test

class QPeerExceptionTest {

    @Test
    fun `QrExpired has correct message`() {
        val ex = QPeerException.QrExpired()
        assertTrue(ex.message!!.contains("expired"))
    }

    @Test
    fun `QrInvalid includes detail`() {
        val ex = QPeerException.QrInvalid("bad format")
        assertTrue(ex.message!!.contains("bad format"))
    }

    @Test
    fun `QrVersionUnsupported includes version`() {
        val ex = QPeerException.QrVersionUnsupported(99)
        assertTrue(ex.message!!.contains("99"))
    }

    @Test
    fun `PskRejected has correct message`() {
        val ex = QPeerException.PskRejected()
        assertTrue(ex.message!!.contains("PSK mismatch"))
    }

    @Test
    fun `PeerNotFoundLocal has correct message`() {
        val ex = QPeerException.PeerNotFoundLocal()
        assertTrue(ex.message!!.contains("mDNS"))
    }

    @Test
    fun `PeerNotFoundDht has correct message`() {
        val ex = QPeerException.PeerNotFoundDht()
        assertTrue(ex.message!!.contains("DHT"))
    }

    @Test
    fun `BootstrapUnreachable has correct message`() {
        val ex = QPeerException.BootstrapUnreachable()
        assertTrue(ex.message!!.contains("bootstrap"))
    }

    @Test
    fun `PeerRejected includes peerId`() {
        val ex = QPeerException.PeerRejected("12D3KooWTest")
        assertTrue(ex.message!!.contains("12D3KooWTest"))
        assertTrue(ex.message!!.contains("allowlist"))
    }

    @Test
    fun `ConnectionLost preserves cause`() {
        val cause = RuntimeException("socket closed")
        val ex = QPeerException.ConnectionLost(cause)
        assertSame(cause, ex.cause)
    }

    @Test
    fun `ConnectionLost without cause`() {
        val ex = QPeerException.ConnectionLost()
        assertNull(ex.cause)
        assertTrue(ex.message!!.contains("Connection lost"))
    }

    @Test
    fun `NotStarted has correct message`() {
        val ex = QPeerException.NotStarted()
        assertTrue(ex.message!!.contains("not started"))
    }

    @Test
    fun `AlreadyStarted has correct message`() {
        val ex = QPeerException.AlreadyStarted()
        assertTrue(ex.message!!.contains("already started"))
    }

    @Test
    fun `InternalError includes detail and cause`() {
        val cause = IllegalStateException("boom")
        val ex = QPeerException.InternalError("something broke", cause)
        assertTrue(ex.message!!.contains("something broke"))
        assertSame(cause, ex.cause)
    }

    @Test
    fun `all exceptions are subclasses of QPeerException`() {
        val exceptions: List<QPeerException> = listOf(
            QPeerException.QrExpired(),
            QPeerException.QrInvalid("x"),
            QPeerException.QrVersionUnsupported(1),
            QPeerException.PskRejected(),
            QPeerException.PeerNotFoundLocal(),
            QPeerException.PeerNotFoundDht(),
            QPeerException.BootstrapUnreachable(),
            QPeerException.PeerRejected("x"),
            QPeerException.ConnectionLost(),
            QPeerException.HolePunchFailed(),
            QPeerException.RelayFull(),
            QPeerException.NotStarted(),
            QPeerException.AlreadyStarted(),
            QPeerException.InternalError("x"),
        )
        exceptions.forEach { ex ->
            assertTrue("${ex::class.simpleName} should be Exception", ex is Exception)
            assertTrue("${ex::class.simpleName} should be QPeerException", ex is QPeerException)
        }
    }
}
