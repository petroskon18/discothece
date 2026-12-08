package app.crate.scanner.data.auth

import java.security.SecureRandom

/**
 * OAuth 1.0a with the PLAINTEXT signature method, as Discogs recommends over HTTPS:
 * the signature is `consumer_secret&token_secret` (token secret empty for the request-token step).
 * Pure functions, so the header format is unit-tested.
 */
object OAuth1 {
    private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"
    private val random = SecureRandom()

    /** RFC 3986 percent-encoding, as OAuth 1.0a requires (space → %20, not +). */
    fun encode(value: String): String = buildString {
        for (b in value.encodeToByteArray()) {
            val c = (b.toInt() and 0xFF).toChar()
            if (c in UNRESERVED) append(c) else append('%').append("%02X".format(b.toInt() and 0xFF))
        }
    }

    fun signature(consumerSecret: String, tokenSecret: String?): String =
        encode(consumerSecret) + "&" + encode(tokenSecret.orEmpty())

    fun nonce(): String = ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it) }

    fun timestamp(nowMillis: Long = System.currentTimeMillis()): String = (nowMillis / 1000).toString()

    /** The `Authorization: OAuth …` header value. Null parameters are left out. */
    fun header(
        consumerKey: String,
        consumerSecret: String,
        token: String? = null,
        tokenSecret: String? = null,
        callback: String? = null,
        verifier: String? = null,
        nonce: String = nonce(),
        timestamp: String = timestamp(),
    ): String {
        val params = linkedMapOf(
            "oauth_consumer_key" to consumerKey,
            "oauth_nonce" to nonce,
            "oauth_token" to token,
            "oauth_signature" to signature(consumerSecret, tokenSecret),
            "oauth_signature_method" to "PLAINTEXT",
            "oauth_timestamp" to timestamp,
            "oauth_callback" to callback,
            "oauth_verifier" to verifier,
            "oauth_version" to "1.0",
        )
        return "OAuth " + params.entries
            .filter { it.value != null }
            .joinToString(", ") { (k, v) -> "$k=\"${encode(v!!)}\"" }
    }

    /** `a=1&b=2` (Discogs' token responses are form-encoded, not JSON). */
    fun parseForm(body: String): Map<String, String> = body.trim().split('&')
        .filter { '=' in it }
        .associate { pair ->
            val (k, v) = pair.split('=', limit = 2)
            java.net.URLDecoder.decode(k, "UTF-8") to java.net.URLDecoder.decode(v, "UTF-8")
        }

    /** What the browser sent back to `crate-scanner://oauth?...`. */
    sealed interface Callback {
        data class Approved(val token: String, val verifier: String) : Callback
        data object Denied : Callback
        data object Invalid : Callback
    }

    fun parseCallback(query: Map<String, String?>): Callback = when {
        query["denied"] != null -> Callback.Denied
        !query["oauth_token"].isNullOrBlank() && !query["oauth_verifier"].isNullOrBlank() ->
            Callback.Approved(query["oauth_token"]!!, query["oauth_verifier"]!!)
        else -> Callback.Invalid
    }
}
