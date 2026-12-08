package app.crate.scanner.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crate.scanner.data.auth.AuthRepository
import app.crate.scanner.data.auth.AuthState
import app.crate.scanner.data.local.FolderEntity
import app.crate.scanner.data.local.LibraryStats
import app.crate.scanner.data.remote.RateLimiter
import app.crate.scanner.data.remote.RateStatus
import app.crate.scanner.data.sync.CollectionRepository
import app.crate.scanner.data.sync.SyncState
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

data class HomeUi(
    val auth: AuthState = AuthState.Loading,
    val folders: List<FolderEntity> = emptyList(),
    val stats: LibraryStats? = null,
    val sync: SyncState = SyncState.Idle,
    val creatingFolder: Boolean = false,
    val rate: RateStatus = RateStatus(),
) {
    val scannerTest: FolderEntity? get() = folders.firstOrNull { it.name == SCANNER_TEST_FOLDER }
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val collection: CollectionRepository,
    limiter: RateLimiter,
) : ViewModel() {
    private val creating = MutableStateFlow(false)

    val ui: StateFlow<HomeUi> = combine(
        auth.state, collection.folders, collection.stats, collection.sync,
        combine(creating, limiter.status) { c, r -> c to r },
    ) { a, f, s, sync, (c, r) ->
        HomeUi(a, f, s, sync, c, r)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUi())

    fun retry() = viewModelScope.launch { auth.refresh() }

    fun rebuild() = collection.fullPull()

    /** Creates the `Scanner Test` folder that all writes go to during development (brief 0.5). */
    fun createScannerTestFolder() = viewModelScope.launch {
        if (ui.value.scannerTest != null || creating.value) return@launch
        creating.value = true
        runCatching { collection.createFolder(SCANNER_TEST_FOLDER) }.onFailure { L.w("Create folder failed", it) }
        creating.value = false
    }
}
