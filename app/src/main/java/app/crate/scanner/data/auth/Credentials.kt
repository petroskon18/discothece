package app.crate.scanner.data.auth

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed interface Credentials {
    /** Discogs personal access token (Settings → Developers); the developer fallback. */
    @Serializable
    @SerialName("token")
    data class PersonalToken(val token: String) : Credentials

    /** OAuth 1.0a access token from signing in with Discogs in the browser. Doesn't expire unless revoked. */
    @Serializable
    @SerialName("oauth")
    data class OAuth(val token: String, val secret: String) : Credentials
}

/** A fresh header per request: OAuth needs a new nonce and timestamp each time. */
fun Credentials.authorizationHeader(consumerKey: String, consumerSecret: String): String = when (this) {
    is Credentials.PersonalToken -> "Discogs token=$token"
    is Credentials.OAuth -> OAuth1.header(consumerKey, consumerSecret, token = token, tokenSecret = secret)
}

enum class CredentialSource { Saved, DebugBuild, OAuth }
