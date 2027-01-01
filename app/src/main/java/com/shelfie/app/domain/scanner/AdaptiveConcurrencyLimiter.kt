package com.shelfie.app.domain.scanner

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred

/**
 * Dynamic coroutine concurrency limiter that starts at [maxPermits] (default 4) and
 * throttles down globally to [throttledPermits] (default 2) whenever any upstream catalog
 * returns HTTP 429. After [throttleCooldownMillis] and [recoverySuccessThreshold] consecutive
 * successful requests, it smoothly recovers back to [maxPermits].
 */
class AdaptiveConcurrencyLimiter(
    private val maxPermits: Int = DEFAULT_MAX_PERMITS,
    private val throttledPermits: Int = DEFAULT_THROTTLED_PERMITS,
    private val recoverySuccessThreshold: Int = DEFAULT_RECOVERY_SUCCESS_THRESHOLD,
    private val throttleCooldownMillis: Long = DEFAULT_THROTTLE_COOLDOWN_MILLIS,
    private val nowMillis: () -> Long = System::currentTimeMillis
) {
    init {
        require(maxPermits >= 1) { "maxPermits must be >= 1" }
        require(throttledPermits in 1..maxPermits) { "throttledPermits must be in 1..maxPermits" }
    }

    private val lock = Any()
    private val waiters = ArrayDeque<CompletableDeferred<Unit>>()
    private var activePermits: Int = 0
    private var currentLimit: Int = maxPermits
    private var consecutiveSuccesses: Int = 0
    private var throttledUntilMillis: Long = 0L

    fun activeCount(): Int = synchronized(lock) { activePermits }

    fun currentPermitLimit(): Int = synchronized(lock) { currentLimit }

    fun isThrottled(): Boolean = synchronized(lock) { currentLimit < maxPermits }

    suspend fun <T> withPermit(block: suspend () -> T): T {
        acquire()
        return try {
            block()
        } finally {
            release()
        }
    }

    suspend fun acquire() {
        val waiter: CompletableDeferred<Unit>? =
            synchronized(lock) {
                if (activePermits < currentLimit && waiters.isEmpty()) {
                    activePermits++
                    null
                } else {
                    CompletableDeferred<Unit>().also { waiters.addLast(it) }
                }
            }

        if (waiter == null) return

        try {
            waiter.await()
        } catch (ce: CancellationException) {
            val grantedBeforeCancel =
                synchronized(lock) {
                    !waiters.remove(waiter) && waiter.isCompleted && !waiter.isCancelled
                }
            if (grantedBeforeCancel) {
                release()
            }
            throw ce
        }
    }

    fun release() {
        synchronized(lock) {
            if (activePermits > 0) {
                activePermits--
            }
            wakeWaitersLocked()
        }
    }

    fun onRateLimited() {
        synchronized(lock) {
            currentLimit = throttledPermits
            consecutiveSuccesses = 0
            throttledUntilMillis = nowMillis() + throttleCooldownMillis
        }
    }

    fun onSuccess() {
        synchronized(lock) {
            if (currentLimit >= maxPermits) return
            if (nowMillis() < throttledUntilMillis) return
            consecutiveSuccesses++
            if (consecutiveSuccesses >= recoverySuccessThreshold) {
                currentLimit = maxPermits
                consecutiveSuccesses = 0
                wakeWaitersLocked()
            }
        }
    }

    private fun wakeWaitersLocked() {
        while (activePermits < currentLimit && waiters.isNotEmpty()) {
            val next = waiters.removeFirst()
            if (next.complete(Unit)) {
                activePermits++
            }
        }
    }

    companion object {
        const val DEFAULT_MAX_PERMITS = 4
        const val DEFAULT_THROTTLED_PERMITS = 2
        const val DEFAULT_RECOVERY_SUCCESS_THRESHOLD = 6
        const val DEFAULT_THROTTLE_COOLDOWN_MILLIS = 4_000L
    }
}
