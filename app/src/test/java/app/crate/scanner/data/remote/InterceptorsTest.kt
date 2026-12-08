package app.crate.scanner.data.remote

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class InterceptorsTest {
    private val server = MockWebServer()
    private lateinit var limiter: RateLimiter

    @Before fun setUp() {
        server.start()
        // Real clock but tiny backoff so the test stays fast.
        limiter = RateLimiter(windowMillis = 60_000, sleep = { Thread.sleep(it.coerceAtMost(20)) })
    }

    @After fun tearDown() = server.shutdown()

    private fun client(apiHost: String = server.hostName) = OkHttpClient.Builder()
        .addInterceptor(RateLimitInterceptor(limiter))
        .addInterceptor(DiscogsHeadersInterceptor("CrateTest/1.0", { "Discogs token=abc" }, apiHost))
        .build()

    @Test
    fun `adds user agent and auth to api host`() {
        server.enqueue(MockResponse().setBody("{}"))
        client().newCall(Request.Builder().url(server.url("/oauth/identity")).build()).execute().close()
        val req = server.takeRequest()
        assertEquals("CrateTest/1.0", req.getHeader("User-Agent"))
        assertEquals("Discogs token=abc", req.getHeader("Authorization"))
    }

    @Test
    fun `keeps an authorization header the request already has`() {
        server.enqueue(MockResponse().setBody("oauth_token=a&oauth_token_secret=b"))
        val own = "OAuth oauth_consumer_key=\"k\""
        client().newCall(Request.Builder().url(server.url("/oauth/request_token")).header("Authorization", own).build()).execute().close()
        assertEquals(own, server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun `a retried request gets a fresh auth header`() {
        var n = 0
        val c = OkHttpClient.Builder()
            .addInterceptor(RateLimitInterceptor(limiter))
            .addInterceptor(DiscogsHeadersInterceptor("CrateTest/1.0", { "OAuth oauth_nonce=\"${++n}\"" }, server.hostName))
            .build()
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "0"))
        server.enqueue(MockResponse().setBody("{}"))
        c.newCall(Request.Builder().url(server.url("/x")).build()).execute().close()
        assertEquals("OAuth oauth_nonce=\"1\"", server.takeRequest().getHeader("Authorization"))
        assertEquals("OAuth oauth_nonce=\"2\"", server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun `never sends auth to other hosts`() {
        server.enqueue(MockResponse().setBody("img"))
        client(apiHost = "api.discogs.com").newCall(Request.Builder().url(server.url("/cover.jpg")).build()).execute().close()
        val req = server.takeRequest()
        assertEquals("CrateTest/1.0", req.getHeader("User-Agent"))
        assertNull(req.getHeader("Authorization"))
    }

    @Test
    fun `retries 429 then returns success and records headers`() {
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "0"))
        server.enqueue(
            MockResponse().setBody("{}")
                .setHeader("X-Discogs-Ratelimit", "60")
                .setHeader("X-Discogs-Ratelimit-Used", "3")
                .setHeader("X-Discogs-Ratelimit-Remaining", "57"),
        )
        val resp = client().newCall(Request.Builder().url(server.url("/x")).build()).execute()
        assertEquals(200, resp.code)
        resp.close()
        assertEquals(2, server.requestCount)
        assertEquals(57, limiter.status.value.remaining)
    }

    @Test
    fun `gives up after max retries and returns the 429`() {
        repeat(4) { server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "0")) }
        val resp = client().newCall(Request.Builder().url(server.url("/x")).build()).execute()
        assertEquals(429, resp.code)
        resp.close()
        assertEquals(4, server.requestCount)
    }
}
