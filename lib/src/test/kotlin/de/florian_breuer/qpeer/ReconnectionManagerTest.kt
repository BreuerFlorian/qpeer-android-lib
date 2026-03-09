package de.florian_breuer.qpeer

import de.florian_breuer.qpeer.network.ReconnectionManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReconnectionManagerTest {

    @Test
    fun `startReconnecting invokes callback after delay`() = runTest {
        val manager = ReconnectionManager(
            scope = backgroundScope,
            initialDelayMs = 1_000L,
            maxDelayMs = 10_000L,
        )

        var attemptCount = 0
        manager.onReconnectAttempt = { attempt ->
            attemptCount = attempt
            true // success on first attempt
        }

        manager.startReconnecting()
        advanceTimeBy(1_001L)
        runCurrent()

        assertEquals(1, attemptCount)
    }

    @Test
    fun `exponential backoff doubles delay`() = runTest {
        val manager = ReconnectionManager(
            scope = backgroundScope,
            initialDelayMs = 1_000L,
            maxDelayMs = 60_000L,
        )

        val attempts = mutableListOf<Int>()
        manager.onReconnectAttempt = { attempt ->
            attempts.add(attempt)
            false // keep failing
        }

        manager.startReconnecting()

        // Attempt 1 at 1s
        advanceTimeBy(1_001L)
        runCurrent()
        assertEquals(1, attempts.size)

        // Attempt 2 at 1s + 2s = 3s
        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(2, attempts.size)

        // Attempt 3 at 3s + 4s = 7s
        advanceTimeBy(4_000L)
        runCurrent()
        assertEquals(3, attempts.size)

        manager.stopReconnecting()
    }

    @Test
    fun `delay is capped at maxDelayMs`() = runTest {
        val manager = ReconnectionManager(
            scope = backgroundScope,
            initialDelayMs = 1_000L,
            maxDelayMs = 5_000L,
        )

        val attempts = mutableListOf<Int>()
        manager.onReconnectAttempt = { attempt ->
            attempts.add(attempt)
            false
        }

        manager.startReconnecting()

        // Attempt 1: 1s delay, Attempt 2: 2s, Attempt 3: 4s, Attempt 4: 5s (capped)
        advanceTimeBy(1_001L); runCurrent() // attempt 1
        advanceTimeBy(2_000L); runCurrent() // attempt 2
        advanceTimeBy(4_000L); runCurrent() // attempt 3
        advanceTimeBy(5_000L); runCurrent() // attempt 4 (capped at 5s)
        assertEquals(4, attempts.size)

        manager.stopReconnecting()
    }

    @Test
    fun `successful reconnect stops further attempts`() = runTest {
        val manager = ReconnectionManager(
            scope = backgroundScope,
            initialDelayMs = 1_000L,
            maxDelayMs = 10_000L,
        )

        var attemptCount = 0
        manager.onReconnectAttempt = { _ ->
            attemptCount++
            true // always succeed
        }

        manager.startReconnecting()
        advanceTimeBy(1_001L)
        runCurrent()
        assertEquals(1, attemptCount)

        // No further attempts after success
        advanceTimeBy(10_000L)
        runCurrent()
        assertEquals(1, attemptCount)
    }

    @Test
    fun `stopReconnecting cancels active reconnection`() = runTest {
        val manager = ReconnectionManager(
            scope = backgroundScope,
            initialDelayMs = 1_000L,
            maxDelayMs = 10_000L,
        )

        var attemptCount = 0
        manager.onReconnectAttempt = { _ ->
            attemptCount++
            false
        }

        manager.startReconnecting()
        manager.stopReconnecting()

        advanceTimeBy(5_000L)
        runCurrent()
        assertEquals(0, attemptCount)
    }

    @Test
    fun `startReconnecting is idempotent when already active`() = runTest {
        val manager = ReconnectionManager(
            scope = backgroundScope,
            initialDelayMs = 1_000L,
            maxDelayMs = 10_000L,
        )

        var attemptCount = 0
        manager.onReconnectAttempt = { _ ->
            attemptCount++
            false
        }

        manager.startReconnecting()
        manager.startReconnecting() // should not create second loop

        advanceTimeBy(1_001L)
        runCurrent()
        assertEquals(1, attemptCount) // only one attempt, not two

        manager.stopReconnecting()
    }

    @Test
    fun `reset clears attempt counter`() = runTest {
        val manager = ReconnectionManager(
            scope = backgroundScope,
            initialDelayMs = 1_000L,
            maxDelayMs = 60_000L,
        )

        manager.reset()
        // Should not throw or have side effects
    }

    @Test
    fun `null callback returns false and loop continues`() = runTest {
        val manager = ReconnectionManager(
            scope = backgroundScope,
            initialDelayMs = 100L,
            maxDelayMs = 1_000L,
        )

        // Don't set onReconnectAttempt (null)
        manager.startReconnecting()
        advanceTimeBy(200L)
        runCurrent()
        // Should not crash, reconnect loop continues

        manager.stopReconnecting()
    }

    @Test
    fun `exception in callback does not crash loop`() = runTest {
        val manager = ReconnectionManager(
            scope = backgroundScope,
            initialDelayMs = 100L,
            maxDelayMs = 1_000L,
        )

        var callCount = 0
        manager.onReconnectAttempt = { _ ->
            callCount++
            if (callCount == 1) throw RuntimeException("boom")
            true // succeed on 2nd attempt
        }

        manager.startReconnecting()
        advanceTimeBy(101L); runCurrent() // attempt 1: throws
        advanceTimeBy(200L); runCurrent() // attempt 2: succeeds
        assertEquals(2, callCount)
    }
}
