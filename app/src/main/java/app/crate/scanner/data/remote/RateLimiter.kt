package app.crate.scanner.data.remote

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class RateStatus(val limit: Int? = null, val remaining: Int? = null, val backingOff: Boolean = false)

/**
 * Client-side limiter for the Discogs API (60 requests per moving 60 s window, per the docs).
 *
 * - Requests take a slot; when [capacity] slots are used inside the window, the caller waits
 *   until the oldest one leaves the window. A small [headroom] keeps us under the server's
 *   moving average.
 * - After each response the server's `X-Discogs-Ratelimit*` headers correct our count:
 *   a lower server limit wins, and if the server has counted more requests than we have
 *   (another client on the same account), we pad our window so we slow down too.
 * - On HTTP 429 every caller pauses: `Retry-After` if given, else 5 s, 10 s, 20 s, 40 s (max one window).
 *
 * Callers are served one at a time, so batch work never bursts in parallel.
 */
class RateLimiter(
    private val limitPerWindow: Int = 60,
    private val windowMillis: Long = 60_000,
    private val headroom: Int = 2,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
    private val sleep: suspend (Long) -> Unit = { delay(it) },
) {
    private val mutex = Mutex()
    private val stamps = ArrayDeque<Long>()
    private var serverLimit = limitPerWindow
    private var blockedUntil = Long.MIN_VALUE
    private var consecutive429 = 0

    private val _status = MutableStateFlow(RateStatus())
    val status: StateFlow<RateStatus> = _status.asStateFlow()

    val capacity: Int get() = (minOf(limitPerWindow, serverLimit) - headroom).coerceAtLeast(1)

    suspend fun acquire() {
        while (true) {
            val wait = mutex.withLock {
                val t = now()
                prune(t)
                when {
                    t < blockedUntil -> blockedUntil - t
                    stamps.size < capacity -> { stamps.addLast(t); 0L }
                    else -> stamps.first() + windowMillis - t
                }
            }
            if (wait <= 0) return
            sleep(wait)
        }
    }

    suspend fun onResponse(limit: Int?, used: Int?, remaining: Int?) = mutex.withLock {
        consecutive429 = 0
        val t = now()
        prune(t)
        if (limit != null && limit > 0) serverLimit = limit
        if (used != null) repeat((used - stamps.size).coerceAtLeast(0)) { stamps.addLast(t) }
        _status.value = RateStatus(limit ?: serverLimit, remaining, backingOff = false)
    }

    suspend fun onTooManyRequests(retryAfterMillis: Long?) = mutex.withLock {
        consecutive429 = (consecutive429 + 1).coerceAtMost(4)
        val backoff = retryAfterMillis ?: minOf(windowMillis, 5_000L shl (consecutive429 - 1))
        blockedUntil = maxOf(blockedUntil, now() + backoff)
        _status.value = _status.value.copy(remaining = 0, backingOff = true)
    }

    private fun prune(t: Long) {
        while (stamps.isNotEmpty() && stamps.first() <= t - windowMillis) stamps.removeFirst()
    }
}
