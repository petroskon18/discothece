package app.crate.scanner.data.auth

import app.crate.scanner.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** A registered Discogs application's consumer key and secret (OAuth 1.0a). */
data class ConsumerKey(val key: String, val secret: String) {
    override fun toString() = "ConsumerKey(…)" // never log the secret
}

/** Where the app key in use came from. */
enum class KeySource {
    /** Baked into a debug build from local.properties. */
    Build,
    /** Pasted by the user in Settings and stored encrypted on this phone. */
    Phone,
}

/**
 * The Discogs app key used to sign requests. Release builds ship without one ("bring your own
 * key"), so no shared secret can be pulled out of the public APK; each user registers their own
 * Discogs application and pastes its key in Settings.
 */
@Singleton
class ConsumerKeys @Inject constructor() {
    private val built = ConsumerKey(BuildConfig.DISCOGS_CONSUMER_KEY, BuildConfig.DISCOGS_CONSUMER_SECRET)
        .takeIf { it.key.isNotBlank() && it.secret.isNotBlank() }

    @Volatile var current: ConsumerKey? = built
        private set

    private val _source = MutableStateFlow(built?.let { KeySource.Build })
    val source: StateFlow<KeySource?> = _source.asStateFlow()

    /** Uses the user's key; null falls back to the build's key (debug) or none (release). */
    fun use(phoneKey: ConsumerKey?) {
        current = phoneKey ?: built
        _source.value = when {
            phoneKey != null -> KeySource.Phone
            built != null -> KeySource.Build
            else -> null
        }
    }
}
