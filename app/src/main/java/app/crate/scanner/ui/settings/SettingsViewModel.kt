package app.crate.scanner.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crate.scanner.data.auth.AuthRepository
import app.crate.scanner.data.auth.AuthState
import app.crate.scanner.data.local.FolderEntity
import app.crate.scanner.data.local.LibraryStats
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
    limiter: RateLimiter,
) : ViewModel() {
    private fun <T> stateOf(f: kotlinx.coroutines.flow.Flow<T>, init: T) = f.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), init)

    val authState: StateFlow<AuthState> = auth.state
    val appearance: StateFlow<Appearance> = stateOf(appearancePrefs.appearance, Appearance.System)
    val folders: StateFlow<List<FolderEntity>> = stateOf(collection.folders, emptyList())
    val stats: StateFlow<LibraryStats?> = stateOf(collection.stats, null)
    val sync: StateFlow<SyncState> = collection.sync
    val rate: StateFlow<RateStatus> = limiter.status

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
        _token.value = TokenUi(message = "Saved token removed from this phone.")
    }

    /** Creates the `Scanner Test` folder that all writes go to during development (brief 0.5). */
    fun createScannerTestFolder() = viewModelScope.launch {
        if (folders.value.any { it.name == SCANNER_TEST_FOLDER } || _creating.value) return@launch
        _creating.value = true
        runCatching { collection.createFolder(SCANNER_TEST_FOLDER) }.onFailure { L.w("Create folder failed", it) }
        _creating.value = false
    }
}
