package com.shelfie.app.domain.scanner

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveConcurrencyLimiterTest {
    @Test
    fun `caps concurrent execution at maxPermits of 4`() = runBlocking {
        val limiter = AdaptiveConcurrencyLimiter(maxPermits = 4, throttledPermits = 2)
        val running = AtomicInteger(0)
        val peak = AtomicInteger(0)

        val jobs =
            (1..12).map {
                async(Dispatchers.Default) {
                    limiter.withPermit {
                        val current = running.incrementAndGet()
                        peak.accumulateAndGet(current, ::maxOf)
                        delay(25)
                        running.decrementAndGet()
                    }
                }
            }
        jobs.awaitAll()

        assertEquals(0, limiter.activeCount())
        assertTrue("Expected parallel execution up to 4, peak was ${peak.get()}", peak.get() in 2..4)
        assertTrue("Peak concurrency must never exceed 4, got ${peak.get()}", peak.get() <= 4)
    }

    @Test
    fun `throttles globally from 4 to 2 on HTTP 429 and recovers after cooldown and successes`() = runBlocking {
        var fakeClock = 1_000L
        val limiter =
            AdaptiveConcurrencyLimiter(
                maxPermits = 4,
                throttledPermits = 2,
                recoverySuccessThreshold = 3,
                throttleCooldownMillis = 2_000L,
                nowMillis = { fakeClock }
            )

        assertEquals(4, limiter.currentPermitLimit())
        assertFalse(limiter.isThrottled())

        limiter.onRateLimited()
        assertEquals(2, limiter.currentPermitLimit())
        assertTrue(limiter.isThrottled())

        // Verify concurrency is capped at 2 while throttled
        val running = AtomicInteger(0)
        val peakWhileThrottled = AtomicInteger(0)
        (1..6)
            .map {
                async(Dispatchers.Default) {
                    limiter.withPermit {
                        val current = running.incrementAndGet()
                        peakWhileThrottled.accumulateAndGet(current, ::maxOf)
                        delay(20)
                        running.decrementAndGet()
                    }
                }
            }.awaitAll()
        assertTrue("Expected peak <= 2 while throttled, got ${peakWhileThrottled.get()}", peakWhileThrottled.get() <= 2)

        // Successes during cooldown must not prematurely restore limit
        repeat(5) { limiter.onSuccess() }
        assertEquals(2, limiter.currentPermitLimit())

        // Advance past cooldown and send recoverySuccessThreshold successes
        fakeClock += 2_500L
        limiter.onSuccess()
        limiter.onSuccess()
        assertEquals(2, limiter.currentPermitLimit())
        limiter.onSuccess()
        assertEquals(4, limiter.currentPermitLimit())
        assertFalse(limiter.isThrottled())
    }

    @Test
    fun `cancelling waiting coroutines does not leak permits`() = runBlocking {
        val limiter = AdaptiveConcurrencyLimiter(maxPermits = 1, throttledPermits = 1)
        limiter.acquire()
        assertEquals(1, limiter.activeCount())

        val waiterJob =
            launch(Dispatchers.Default) {
                limiter.withPermit {
                    delay(1_000)
                }
            }
        delay(20)
        waiterJob.cancel()
        waiterJob.join()

        limiter.release()
        assertEquals(0, limiter.activeCount())

        // Next acquisition must succeed immediately without hanging
        val acquired =
            limiter.withPermit {
                assertEquals(1, limiter.activeCount())
                true
            }
        assertTrue(acquired)
        assertEquals(0, limiter.activeCount())
    }
}
