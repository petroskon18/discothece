package app.crate.scanner.data.remote

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/** Debug builds only (set by DebugReceiver's OFFLINE action): Discogs calls fail as if there were no connection. */
object SimulatedOffline {
    @Volatile var on: Boolean = false
}

/** Supplies the current `Authorization` header value, or null when signed out. */
fun interface AuthHeaderProvider {
    fun authorizationHeader(): String?
}

/**
 * Adds the app's User-Agent to every request and the auth header only to requests
 * for [apiHost], so credentials never go to image hosts or anywhere else.
 */
class DiscogsHeadersInterceptor(
    private val userAgent: String,
    private val auth: AuthHeaderProvider,
    private val apiHost: String = DISCOGS_API_HOST,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        val b = req.newBuilder().header("User-Agent", userAgent)
        if (req.url.host == apiHost) {
            if (SimulatedOffline.on) throw IOException("Simulated offline (debug)")
            // A request that already carries one (the OAuth sign-in steps) keeps its own.
            if (req.header("Authorization") == null) auth.authorizationHeader()?.let { b.header("Authorization", it) }
        }
        return chain.proceed(b.build())
    }
}
