package de.florian_breuer.qpeer

import de.florian_breuer.qpeer.util.Logger
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class LoggerTest {

    @After
    fun tearDown() {
        Logger.enabled = true // restore default
    }

    @Test
    fun `enabled is true by default`() {
        assertTrue(Logger.enabled)
    }

    @Test
    fun `logging methods do not throw when enabled`() {
        Logger.enabled = true
        // unitTests.isReturnDefaultValues = true means android.util.Log returns 0
        Logger.d("debug message")
        Logger.i("info message")
        Logger.w("warning message")
        Logger.w("warning with throwable", RuntimeException("test"))
        Logger.e("error message")
        Logger.e("error with throwable", RuntimeException("test"))
    }

    @Test
    fun `logging methods do not throw when disabled`() {
        Logger.enabled = false
        Logger.d("debug message")
        Logger.i("info message")
        Logger.w("warning message")
        Logger.e("error message")
    }

    @Test
    fun `enabled can be toggled`() {
        Logger.enabled = false
        assertFalse(Logger.enabled)
        Logger.enabled = true
        assertTrue(Logger.enabled)
    }
}
