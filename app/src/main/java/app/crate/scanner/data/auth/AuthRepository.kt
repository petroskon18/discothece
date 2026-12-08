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

@Singleton
class AuthRepository @Inject constructor(
    private val store: CredentialStore,
    private val holder: CredentialHolder,
    private val api: DiscogsApi,
    @ApplicationScope scope: CoroutineScope,
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow<AuthState>(AuthState.Loading)
    val state: StateFlow<AuthState> = _state.asStateFlow()

    private var source: CredentialSource = CredentialSource.Saved

    init {
        scope.launch { restore() }
    }

    private suspend fun restore() = mutex.withLock {
        val saved = runCatching { store.load() }
            .onFailure { L.w("Could not read saved credentials", it) }
            .getOrNull()
        when {
            saved != null -> { holder.current = saved; source = CredentialSource.Saved }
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
        holder.current = Credentials.PersonalToken(token.trim())
        source = CredentialSource.Saved
        val result = check()
        if (result is AuthState.SignedIn) {
            store.save(holder.current!!)
            _state.value = result
        } else {
            holder.current = previous.first
            source = previous.second
        }
        result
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
