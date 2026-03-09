package de.florian_breuer.qpeer

import de.florian_breuer.qpeer.api.QPeerState
import org.junit.Assert.*
import org.junit.Test

class QPeerStateTest {

    @Test
    fun `Stopped is not running`() {
        assertFalse(QPeerState.Stopped.isRunning)
    }

    @Test
    fun `Starting is not running`() {
        assertFalse(QPeerState.Starting.isRunning)
    }

    @Test
    fun `Running is running`() {
        assertTrue(QPeerState.Running.isRunning)
    }

    @Test
    fun `Pairing is running`() {
        assertTrue(QPeerState.Pairing.isRunning)
    }

    @Test
    fun `Error is not running`() {
        assertFalse(QPeerState.Error(RuntimeException("test")).isRunning)
    }

    @Test
    fun `Error carries cause`() {
        val cause = IllegalStateException("boom")
        val state = QPeerState.Error(cause)
        assertSame(cause, state.cause)
    }

    @Test
    fun `data object states are singletons`() {
        assertSame(QPeerState.Stopped, QPeerState.Stopped)
        assertSame(QPeerState.Starting, QPeerState.Starting)
        assertSame(QPeerState.Running, QPeerState.Running)
        assertSame(QPeerState.Pairing, QPeerState.Pairing)
    }
}
