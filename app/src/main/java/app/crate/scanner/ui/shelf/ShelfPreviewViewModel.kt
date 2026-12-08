package app.crate.scanner.ui.shelf

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crate.scanner.data.local.ShelfItem
import app.crate.scanner.data.release.CoverColors
import app.crate.scanner.data.release.ReleaseRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ShelfPreviewViewModel @Inject constructor(
    repo: ReleaseRepository,
    private val colors: CoverColors,
) : ViewModel() {
    val items: StateFlow<List<ShelfItem>?> = repo.wantShelf.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch {
            repo.wantShelf.collect { list ->
                list.filter { it.spineArgb == null }.forEach { launch { colors.ensure(it.release.id, it.release.coverImage) } }
            }
        }
    }
}
