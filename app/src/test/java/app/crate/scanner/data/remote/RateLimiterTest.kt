package app.crate.scanner.data.remote

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RateLimiterTest {

    private fun TestScope.limiter(limit: Int = 60, headroom: Int = 2) =
        RateLimiter(limitPerWindow = limit, windowMillis = 60_000, headroom = headroom, now = { currentTime }, sleep = { delay(it) })

    @Test
    fun `requests up to capacity go through immediately`() = runTest {
        val l = limiter()
        repeat(58) { l.acquire() }
        assertEquals(0L, currentTime)
    }

    @Test
    fun `request over capacity waits until the oldest leaves the window`() = runTest {
        val l = limiter()
        repeat(58) { l.acquire() }
        l.acquire()
        assertEquals(60_000L, currentTime)
    }

    @Test
    fun `a batch of 120 never exceeds capacity in any 60s window`() = runTest {
        val l = limiter()
        val times = mutableListOf<Long>()
        repeat(120) { l.acquire(); times += currentTime; delay(100) }
        for (i in times.indices) {
            val inWindow = times.count { it > times[i] - 60_000 && it <= times[i] }
            assertTrue("window ending ${times[i]} had $inWindow", inWindow <= 58)
        }
    }

    @Test
    fun `server reporting more usage than we counted slows us down`() = runTest {
        val l = limiter()
        l.acquire()
        l.onResponse(limit = 60, used = 58, remaining = 2)
        l.acquire()
        assertEquals(60_000L, currentTime)
    }

    @Test
    fun `lower server limit wins`() = runTest {
        val l = limiter()
        l.onResponse(limit = 25, used = 0, remaining = 25)
        assertEquals(23, l.capacity)
    }

    @Test
    fun `429 pauses with growing backoff and resets after success`() = runTest {
        val l = limiter()
        l.onTooManyRequests(null)
        l.acquire()
        assertEquals(5_000L, currentTime)
        l.onTooManyRequests(null)
        l.acquire()
        assertEquals(15_000L, currentTime)
        l.onResponse(60, 2, 58)
        l.onTooManyRequests(null)
        l.acquire()
        assertEquals(20_000L, currentTime)
    }

    @Test
    fun `Retry-After is honoured`() = runTest {
        val l = limiter()
        l.onTooManyRequests(retryAfterMillis = 12_000)
        l.acquire()
        assertEquals(12_000L, currentTime)
        assertTrue(l.status.value.backingOff)
    }

    @Test
    fun `window resets after a quiet minute`() = runTest {
        val l = limiter()
        repeat(58) { l.acquire() }
        delay(60_001)
        val t = currentTime
        repeat(58) { l.acquire() }
        assertEquals(t, currentTime)
    }
}
