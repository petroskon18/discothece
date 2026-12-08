package app.crate.scanner.ui.release

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crate.scanner.data.local.CopyNoteRow
import app.crate.scanner.data.local.CopyRow
import app.crate.scanner.data.local.LibraryDao
import app.crate.scanner.data.local.ShelfItem
import app.crate.scanner.data.local.WantEntity
import app.crate.scanner.data.release.CoverColors
import app.crate.scanner.data.release.ReleaseRepository
import app.crate.scanner.data.remote.ReleaseDto
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ReleaseViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val repo: ReleaseRepository,
    private val colors: CoverColors,
    dao: LibraryDao,
) : ViewModel() {
    val id: Long = checkNotNull(saved.get<Long>("id"))

    val item: StateFlow<ShelfItem?> = repo.shelfItem(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val detail: StateFlow<ReleaseDto?> = repo.detail(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val copies: StateFlow<List<CopyRow>> = dao.observeCopies(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val copyNotes: StateFlow<List<CopyNoteRow>> = dao.observeCopyNotes(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val want: StateFlow<WantEntity?> = dao.observeWant(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    init {
        viewModelScope.launch {
            repo.refreshDetail(id)
            _loading.value = false
        }
        viewModelScope.launch {
            val r = repo.shelfItem(id).filterNotNull().first()
            if (r.spineArgb == null) colors.ensure(id, r.release.coverImage)
        }
    }
}
