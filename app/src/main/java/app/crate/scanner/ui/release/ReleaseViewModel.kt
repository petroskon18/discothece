package app.crate.scanner.ui.release

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crate.scanner.data.local.CopyEditEntity
import app.crate.scanner.data.local.FieldEntity
import app.crate.scanner.data.local.FolderEntity
import app.crate.scanner.data.local.NoteEntity
import app.crate.scanner.data.local.WantEditEntity
import app.crate.scanner.data.outbox.CopyChange
import app.crate.scanner.data.outbox.EditResult
import app.crate.scanner.data.outbox.OutboxRepository
import app.crate.scanner.data.settings.SafetyPrefs
import app.crate.scanner.data.sync.CollectionRepository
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
    private val outbox: OutboxRepository,
    private val collection: CollectionRepository,
    safety: SafetyPrefs,
) : ViewModel() {
    val id: Long = checkNotNull(saved.get<Long>("id"))

    val item: StateFlow<ShelfItem?> = repo.shelfItem(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val detail: StateFlow<ReleaseDto?> = repo.detail(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val copies: StateFlow<List<CopyRow>> = dao.observeCopies(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val want: StateFlow<WantEntity?> = dao.observeWant(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun <T> stateOf(f: kotlinx.coroutines.flow.Flow<T>, init: T) = f.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), init)

    val notes: StateFlow<List<NoteEntity>> = stateOf(dao.observeNotes(id), emptyList())
    val fields: StateFlow<List<FieldEntity>> = stateOf(dao.observeFields(), emptyList())
    val folders: StateFlow<List<FolderEntity>> = stateOf(collection.folders, emptyList())
    val copyEdits: StateFlow<List<CopyEditEntity>> = stateOf(outbox.copyEdits(id), emptyList())
    val wantEdit: StateFlow<WantEditEntity?> = stateOf(outbox.wantEdit(id), null)
    val testOnly: StateFlow<Boolean> = stateOf(safety.testOnly, true)

    /** Why the last edit wasn't made (test mode, bad value…), shown until dismissed. */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    fun dismissMessage() { _message.value = null }

    private fun act(block: suspend () -> EditResult) = viewModelScope.launch {
        _message.value = (block() as? EditResult.Blocked)?.reason
    }

    fun move(instanceId: Long, folderId: Long) = act { outbox.edit(instanceId, CopyChange.Move(folderId)) }
    /** One rating per release on Discogs: always sent through the same (first) copy, so edits fold into one row. */
    fun rate(rating: Int) = act {
        val first = copies.value.minByOrNull { it.instanceId } ?: return@act EditResult.Ok
        outbox.edit(first.instanceId, CopyChange.Rate(rating))
    }
    fun setField(instanceId: Long, fieldId: Long, value: String) = act { outbox.edit(instanceId, CopyChange.Field(fieldId, value)) }
    fun remove(instanceId: Long) = act { outbox.edit(instanceId, CopyChange.Remove) }
    fun setWanted(want: Boolean) = act { outbox.setWanted(id, want) }
    fun retrySync() = viewModelScope.launch { outbox.retryFailed() }

    /** Drops a change Discogs refused, then re-pulls so the page shows Discogs' values again. */
    fun discard(instanceId: Long?) = viewModelScope.launch {
        if (instanceId != null) outbox.discardCopyEdit(instanceId) else outbox.discardWantEdit(id)
        collection.fullPull()
    }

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
