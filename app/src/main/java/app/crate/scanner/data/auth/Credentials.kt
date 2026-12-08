package app.crate.scanner.data.auth

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed interface Credentials {
    /** Discogs personal access token (Settings → Developers). OAuth arrives in phase 8. */
    @Serializable
    @SerialName("token")
    data class PersonalToken(val token: String) : Credentials
}

fun Credentials.authorizationHeader(): String = when (this) {
    is Credentials.PersonalToken -> "Discogs token=$token"
}

enum class CredentialSource { Saved, DebugBuild }
