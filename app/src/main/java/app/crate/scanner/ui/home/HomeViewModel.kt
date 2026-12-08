package app.crate.scanner.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crate.scanner.data.auth.AuthRepository
import app.crate.scanner.data.auth.AuthState
import app.crate.scanner.data.remote.DiscogsApi
import app.crate.scanner.data.remote.FolderDto
import app.crate.scanner.data.remote.FolderNameBody
import app.crate.scanner.data.remote.RateLimiter
import app.crate.scanner.data.remote.RateStatus
import app.crate.scanner.util.L
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

const val SCANNER_TEST_FOLDER = "Scanner Test"

sealed interface FoldersState {
    data object Idle : FoldersState
    data object Loading : FoldersState
    data class Loaded(val folders: List<FolderDto>) : FoldersState
    data object Failed : FoldersState
}

data class HomeUi(
    val auth: AuthState = AuthState.Loading,
    val folders: FoldersState = FoldersState.Idle,
    val creatingFolder: Boolean = false,
    val rate: RateStatus = RateStatus(),
) {
    val scannerTest: FolderDto? get() = (folders as? FoldersState.Loaded)?.folders?.firstOrNull { it.name == SCANNER_TEST_FOLDER }
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val api: DiscogsApi,
    limiter: RateLimiter,
) : ViewModel() {
    private val folders = MutableStateFlow<FoldersState>(FoldersState.Idle)
    private val creating = MutableStateFlow(false)

    val ui: StateFlow<HomeUi> = combine(auth.state, folders, creating, limiter.status) { a, f, c, r ->
        HomeUi(a, f, c, r)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUi())

    init {
        viewModelScope.launch {
            auth.state.collect { s ->
                if (s is AuthState.SignedIn) loadFolders(s.username) else folders.value = FoldersState.Idle
            }
        }
    }

    fun retry() = viewModelScope.launch { auth.refresh() }

    private suspend fun loadFolders(username: String) {
        folders.value = FoldersState.Loading
        folders.value = runCatching { api.folders(username).folders }
            .onFailure { L.w("Folder list failed", it) }
            .fold({ FoldersState.Loaded(it) }, { FoldersState.Failed })
    }

    /** Creates the `Scanner Test` folder that all writes go to during development (brief 0.5). */
    fun createScannerTestFolder() = viewModelScope.launch {
        val user = (auth.state.value as? AuthState.SignedIn)?.username ?: return@launch
        if (ui.value.scannerTest != null || creating.value) return@launch
        creating.value = true
        runCatching { api.createFolder(user, FolderNameBody(SCANNER_TEST_FOLDER)) }
            .onFailure { L.w("Create folder failed", it) }
        creating.value = false
        loadFolders(user)
    }
}
