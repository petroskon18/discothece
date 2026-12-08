package app.crate.scanner.data.remote

import app.crate.scanner.util.L
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Response

/** Puts every API call through [RateLimiter] and retries HTTP 429 up to [maxRetries] times. */
class RateLimitInterceptor(
    private val limiter: RateLimiter,
    private val maxRetries: Int = 3,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        var attempt = 0
        while (true) {
            runBlocking { limiter.acquire() }
            val resp = chain.proceed(chain.request())
            if (resp.code == 429 && attempt < maxRetries) {
                attempt++
                val retryAfter = resp.header("Retry-After")?.toLongOrNull()?.times(1000)
                resp.close()
                L.w("429 on ${chain.request().url.encodedPath}, backing off (attempt $attempt)")
                runBlocking { limiter.onTooManyRequests(retryAfter) }
                continue
            }
            val limit = resp.header("X-Discogs-Ratelimit")?.toIntOrNull()
            val used = resp.header("X-Discogs-Ratelimit-Used")?.toIntOrNull()
            val remaining = resp.header("X-Discogs-Ratelimit-Remaining")?.toIntOrNull()
            runBlocking { limiter.onResponse(limit, used, remaining) }
            L.d("${chain.request().method} ${chain.request().url.encodedPath} -> ${resp.code} (remaining=$remaining)")
            return resp
        }
    }
}
