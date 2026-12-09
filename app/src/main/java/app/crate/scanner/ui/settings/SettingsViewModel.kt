package app.crate.scanner.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crate.scanner.data.auth.AuthRepository
import app.crate.scanner.data.auth.AuthState
import app.crate.scanner.data.auth.KeyCheck
import app.crate.scanner.data.auth.KeySource
import app.crate.scanner.data.auth.SignInState
import app.crate.scanner.data.local.FolderEntity
import app.crate.scanner.data.local.LibraryStats
import app.crate.scanner.data.local.OutboxCounts
import app.crate.scanner.data.outbox.EditResult
import app.crate.scanner.data.outbox.OutboxRepository
import app.crate.scanner.data.settings.SafetyPrefs
import app.crate.scanner.data.remote.RateLimiter
import app.crate.scanner.data.remote.RateStatus
import app.crate.scanner.data.settings.Appearance
import app.crate.scanner.data.settings.AppearancePrefs
import app.crate.scanner.data.sync.CollectionRepository
import app.crate.scanner.data.sync.SyncState
import app.crate.scanner.util.L
import app.crate.scanner.data.scan.SCANNER_TEST_FOLDER
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject


data class TokenUi(val checking: Boolean = false, val message: String? = null)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val collection: CollectionRepository,
    private val appearancePrefs: AppearancePrefs,
    private val outbox: OutboxRepository,
    private val safety: SafetyPrefs,
    limiter: RateLimiter,
) : ViewModel() {
    private fun <T> stateOf(f: kotlinx.coroutines.flow.Flow<T>, init: T) = f.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), init)

    val authState: StateFlow<AuthState> = auth.state
    val signIn: StateFlow<SignInState> = auth.signIn
    val appKey: StateFlow<KeySource?> = auth.appKey

    private val _appKeyUi = MutableStateFlow(TokenUi())
    val appKeyUi: StateFlow<TokenUi> = _appKeyUi.asStateFlow()

    fun saveAppKey(key: String, secret: String) = viewModelScope.launch {
        _appKeyUi.value = TokenUi(checking = true)
        _appKeyUi.value = TokenUi(
            message = when (auth.saveAppKey(key, secret)) {
                KeyCheck.Saved -> "Discogs accepted the key. You can sign in now."
                KeyCheck.Rejected -> "Discogs didn't accept that key and secret. Check both and try again."
                KeyCheck.Unreachable -> "Couldn't reach Discogs. Nothing was saved."
            },
        )
    }

    fun removeAppKey() = viewModelScope.launch {
        auth.removeAppKey()
        _appKeyUi.value = TokenUi(message = "App key removed from this phone.")
    }

    /** Returns the Discogs page to open in a Custom Tab, or null (the reason is in [signIn]). */
    suspend fun beginSignIn(): String? = auth.beginSignIn()
    fun cancelSignIn() = auth.cancelSignIn()
    val appearance: StateFlow<Appearance> = stateOf(appearancePrefs.appearance, Appearance.System)
    val folders: StateFlow<List<FolderEntity>> = stateOf(collection.folders, emptyList())
    val stats: StateFlow<LibraryStats?> = stateOf(collection.stats, null)
    val sync: StateFlow<SyncState> = collection.sync
    val rate: StateFlow<RateStatus> = limiter.status

    val outboxCounts: StateFlow<OutboxCounts> = stateOf(outbox.counts, OutboxCounts(0, 0))
    val testOnly: StateFlow<Boolean> = stateOf(safety.testOnly, true)

    /** Result line under the folder list ("Couldn't reach Discogs…"); null when the last change worked. */
    private val _folderMessage = MutableStateFlow<String?>(null)
    val folderMessage: StateFlow<String?> = _folderMessage.asStateFlow()
    private val _folderBusy = MutableStateFlow(false)
    val folderBusy: StateFlow<Boolean> = _folderBusy.asStateFlow()

    private fun folderOp(block: suspend () -> EditResult) = viewModelScope.launch {
        if (_folderBusy.value) return@launch
        _folderBusy.value = true
        _folderMessage.value = (block() as? EditResult.Blocked)?.reason
        _folderBusy.value = false
    }

    fun createFolder(name: String) = folderOp { outbox.createFolder(name) }
    fun renameFolder(id: Long, name: String) = folderOp { outbox.renameFolder(id, name) }
    fun deleteFolder(id: Long) = folderOp { outbox.deleteFolder(id) }
    fun setTestOnly(on: Boolean) = viewModelScope.launch { safety.setTestOnly(on) }
    fun retrySync() = viewModelScope.launch { outbox.retryFailed() }

    private val _token = MutableStateFlow(TokenUi())
    val token: StateFlow<TokenUi> = _token.asStateFlow()
    private val _creating = MutableStateFlow(false)
    val creatingFolder: StateFlow<Boolean> = _creating.asStateFlow()

    fun setAppearance(a: Appearance) = viewModelScope.launch { appearancePrefs.set(a) }
    fun retry() = viewModelScope.launch { auth.refresh() }
    fun rebuild() = collection.fullPull()

    fun saveToken(token: String) = viewModelScope.launch {
        if (token.isBlank()) return@launch
        _token.value = TokenUi(checking = true)
        val result = auth.usePersonalToken(token)
        _token.value = TokenUi(
            message = when (result) {
                is AuthState.SignedIn -> "Saved. Signed in as ${result.username}."
                AuthState.Rejected -> "Discogs didn't accept that token."
                else -> "Couldn't reach Discogs. Nothing was saved."
            },
        )
    }

    fun signOut() = viewModelScope.launch {
        auth.signOut()
        _token.value = TokenUi(message = "Signed out. The sign-in was removed from this phone.")
    }

    /** Creates the `Scanner Test` folder that all writes go to during development (brief 0.5). */
    fun createScannerTestFolder() = viewModelScope.launch {
        if (folders.value.any { it.name == SCANNER_TEST_FOLDER } || _creating.value) return@launch
        _creating.value = true
        runCatching { collection.createFolder(SCANNER_TEST_FOLDER) }.onFailure { L.w("Create folder failed", it) }
        _creating.value = false
    }
}
