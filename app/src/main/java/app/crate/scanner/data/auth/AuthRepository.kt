package app.crate.scanner.data.auth

import app.crate.scanner.BuildConfig
import app.crate.scanner.data.remote.DiscogsApi
import app.crate.scanner.di.ApplicationScope
import app.crate.scanner.util.L
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

sealed interface AuthState {
    data object Loading : AuthState
    data object SignedOut : AuthState
    data class SignedIn(val username: String, val source: CredentialSource) : AuthState
    data object Rejected : AuthState
    data class Unreachable(val source: CredentialSource) : AuthState
}

/** Progress of "Sign in with Discogs" (OAuth in the browser). */
sealed interface SignInState {
    data object Idle : SignInState
    data object Starting : SignInState
    /** The Discogs page is open in the browser; waiting for crate-scanner://oauth. */
    data object InBrowser : SignInState
    data object Finishing : SignInState
    data class Failed(val message: String) : SignInState
}

enum class KeyCheck { Saved, Rejected, Unreachable }

@Singleton
class AuthRepository @Inject constructor(
    private val store: CredentialStore,
    private val holder: CredentialHolder,
    private val api: DiscogsApi,
    private val oauth: OAuthClient,
    private val keys: ConsumerKeys,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow<AuthState>(AuthState.Loading)
    val state: StateFlow<AuthState> = _state.asStateFlow()

    private var source: CredentialSource = CredentialSource.Saved

    private val _signIn = MutableStateFlow<SignInState>(SignInState.Idle)
    val signIn: StateFlow<SignInState> = _signIn.asStateFlow()
    /** Which Discogs app key sign-in uses; null means the user still has to add one. */
    val appKey: StateFlow<KeySource?> = keys.source

    init {
        scope.launch { restore() }
    }

    private suspend fun restore() = mutex.withLock {
        runCatching { store.loadConsumer() }
            .onFailure { L.w("Could not read the saved app key", it) }
            .getOrNull()?.let(keys::use)
        val saved = runCatching { store.load() }
            .onFailure { L.w("Could not read saved credentials", it) }
            .getOrNull()
        when {
            saved != null -> {
                holder.current = saved
                source = if (saved is Credentials.OAuth) CredentialSource.OAuth else CredentialSource.Saved
            }
            BuildConfig.DEV_TOKEN.isNotBlank() -> {
                holder.current = Credentials.PersonalToken(BuildConfig.DEV_TOKEN)
                source = CredentialSource.DebugBuild
            }
            else -> { _state.value = AuthState.SignedOut; return@withLock }
        }
        _state.value = check()
    }

    /** Re-checks the current credentials against `/oauth/identity`. */
    suspend fun refresh() = mutex.withLock {
        if (holder.current == null) _state.value = AuthState.SignedOut else _state.value = check()
    }

    /** Checks a pasted token first and saves it only if Discogs accepts it. */
    suspend fun usePersonalToken(token: String): AuthState = mutex.withLock {
        val previous = holder.current to source
        val previousState = _state.value
        holder.current = Credentials.PersonalToken(token.trim())
        source = CredentialSource.Saved
        val result = check()
        if (result is AuthState.SignedIn) {
            store.save(holder.current!!)
            _state.value = result
        } else {
            holder.current = previous.first
            source = previous.second
            _state.value = previousState
        }
        result
    }

    /** Step 1: gets a request token and returns the Discogs page to open in the browser. */
    suspend fun beginSignIn(): String? {
        if (!oauth.configured) {
            _signIn.value = SignInState.Failed("Add your Discogs app key first.")
            return null
        }
        _signIn.value = SignInState.Starting
        return try {
            val request = oauth.requestToken(BuildConfig.OAUTH_CALLBACK)
            store.savePending(request)
            _signIn.value = SignInState.InBrowser
            oauth.authorizeUrl(request)
        } catch (e: OAuthRefused) {
            L.w("Request token refused: ${e.code}")
            _signIn.value = SignInState.Failed("Discogs refused the app's sign-in request (HTTP ${e.code}).")
            null
        } catch (e: IOException) {
            _signIn.value = SignInState.Failed("Couldn't reach Discogs. Check the connection and try again.")
            null
        }
    }

    /** The browser came back to crate-scanner://oauth. Runs in the app scope so leaving a screen can't cut it short. */
    fun onCallback(query: Map<String, String?>) {
        scope.launch { finishSignIn(query) }
    }

    fun cancelSignIn() {
        if (_signIn.value !is SignInState.Finishing) _signIn.value = SignInState.Idle
    }

    private suspend fun finishSignIn(query: Map<String, String?>) = mutex.withLock {
        val pending = runCatching { store.loadPending() }.getOrNull()
        when (val cb = OAuth1.parseCallback(query)) {
            OAuth1.Callback.Denied -> {
                store.clearPending()
                _signIn.value = SignInState.Failed("You declined on Discogs. Nothing changed.")
            }
            OAuth1.Callback.Invalid -> _signIn.value = SignInState.Failed("Discogs sent back an incomplete answer. Try again.")
            is OAuth1.Callback.Approved -> {
                if (pending == null || pending.token != cb.token) {
                    _signIn.value = SignInState.Failed("That sign-in has expired. Try again.")
                    return@withLock
                }
                _signIn.value = SignInState.Finishing
                val previous = holder.current to source
                val previousState = _state.value
                try {
                    val creds = oauth.accessToken(pending, cb.verifier)
                    store.clearPending()
                    holder.current = creds
                    source = CredentialSource.OAuth
                    val result = check()
                    if (result is AuthState.SignedIn) {
                        store.save(creds)
                        _state.value = result
                        _signIn.value = SignInState.Idle
                        L.d("Signed in with OAuth")
                    } else {
                        holder.current = previous.first; source = previous.second; _state.value = previousState
                        _signIn.value = SignInState.Failed("Discogs didn't accept the new sign-in. Try again.")
                    }
                } catch (e: OAuthRefused) {
                    L.w("Access token refused: ${e.code}")
                    _signIn.value = SignInState.Failed(
                        if (e.code == 400) "Discogs didn't confirm the approval. Try again." else "That sign-in has expired. Try again.",
                    )
                } catch (e: IOException) {
                    _signIn.value = SignInState.Failed("Lost the connection while finishing sign-in. Try again.")
                }
            }
        }
    }

    /** Tries a pasted app key with Discogs (a request token nobody uses) and saves it only if accepted. */
    suspend fun saveAppKey(key: String, secret: String): KeyCheck {
        val candidate = ConsumerKey(key.trim(), secret.trim())
        if (candidate.key.isEmpty() || candidate.secret.isEmpty()) return KeyCheck.Rejected
        return try {
            oauth.requestToken(BuildConfig.OAUTH_CALLBACK, with = candidate)
            store.saveConsumer(candidate)
            keys.use(candidate)
            _signIn.value = SignInState.Idle
            KeyCheck.Saved
        } catch (e: OAuthRefused) {
            L.w("App key refused: ${e.code}")
            KeyCheck.Rejected
        } catch (e: IOException) {
            KeyCheck.Unreachable
        }
    }

    /** Forgets the user's app key. Discogs sign-ins were issued to that key, so they go too. */
    suspend fun removeAppKey() = mutex.withLock {
        store.clearConsumer()
        keys.use(null)
        if (holder.current is Credentials.OAuth) {
            store.clear()
            holder.current = null
            _state.value = AuthState.SignedOut
        }
    }

    suspend fun signOut() = mutex.withLock {
        store.clear()
        holder.current = null
        _state.value = AuthState.SignedOut
    }

    private suspend fun check(): AuthState = try {
        _state.value = AuthState.Loading
        val id = api.identity()
        L.d("Signed in (${source.name})")
        AuthState.SignedIn(id.username, source)
    } catch (e: HttpException) {
        if (e.code() == 401 || e.code() == 403) AuthState.Rejected else AuthState.Unreachable(source)
    } catch (e: IOException) {
        AuthState.Unreachable(source)
    }
}
