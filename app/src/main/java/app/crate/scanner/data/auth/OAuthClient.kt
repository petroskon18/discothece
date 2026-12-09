package app.crate.scanner.data.auth

import app.crate.scanner.data.remote.DISCOGS_API_BASE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** A request token waiting for the user to approve it in the browser (valid ~15 minutes). */
data class RequestToken(val token: String, val secret: String)

/** Discogs refused a sign-in step (401 bad key/expired token, 400 bad verifier); body is plain text. */
class OAuthRefused(val code: Int, message: String) : Exception(message)

/**
 * The two server steps of Discogs' OAuth 1.0a flow. Goes through the shared OkHttp client
 * (User-Agent, rate limiter); these requests carry their own Authorization header.
 */
@Singleton
class OAuthClient @Inject constructor(private val client: OkHttpClient, private val keys: ConsumerKeys) {
    private val app: ConsumerKey get() = keys.current ?: throw OAuthRefused(401, "No Discogs app key")

    val configured: Boolean get() = keys.current != null

    /** Step 1. [with] lets Settings try a pasted key before saving it. */
    suspend fun requestToken(callback: String, with: ConsumerKey = app): RequestToken {
        val form = call(
            Request.Builder().url(DISCOGS_API_BASE + "oauth/request_token").get(),
            OAuth1.header(with.key, with.secret, callback = callback),
        )
        return RequestToken(form.getValue("oauth_token"), form.getValue("oauth_token_secret"))
    }

    fun authorizeUrl(token: RequestToken): String =
        "https://www.discogs.com/oauth/authorize?oauth_token=" + OAuth1.encode(token.token)

    suspend fun accessToken(request: RequestToken, verifier: String): Credentials.OAuth {
        val form = call(
            Request.Builder().url(DISCOGS_API_BASE + "oauth/access_token").post(ByteArray(0).toRequestBody()),
            OAuth1.header(app.key, app.secret, token = request.token, tokenSecret = request.secret, verifier = verifier),
        )
        return Credentials.OAuth(form.getValue("oauth_token"), form.getValue("oauth_token_secret"))
    }

    private suspend fun call(builder: Request.Builder, authorization: String): Map<String, String> = withContext(Dispatchers.IO) {
        val request = builder
            .header("Authorization", authorization)
            .header("Content-Type", "application/x-www-form-urlencoded")
            .build()
        client.newCall(request).execute().use { resp ->
            val body = resp.body.string()
            if (!resp.isSuccessful) throw OAuthRefused(resp.code, body.take(200).ifBlank { "HTTP ${resp.code}" })
            val form = OAuth1.parseForm(body)
            if ("oauth_token" !in form || "oauth_token_secret" !in form) throw IOException("Unexpected answer from Discogs")
            form
        }
    }
}
