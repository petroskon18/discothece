package app.crate.scanner.ui.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crate.scanner.data.local.FolderEntity
import app.crate.scanner.data.local.LibraryDao
import app.crate.scanner.data.local.LibraryStats
import app.crate.scanner.data.release.CoverColors
import app.crate.scanner.data.sync.CollectionRepository
import app.crate.scanner.data.sync.SyncState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class ViewMode { Shelf, Covers }

data class LibraryUi(
    val loaded: Boolean = false,
    val scope: Scope = Scope.Collection,
    val view: ViewMode = ViewMode.Shelf,
    val query: LibraryQuery = LibraryQuery(),
    val shelves: List<ShelfGroup> = emptyList(),
    val shown: Int = 0,
    val totalInScope: Int = 0,
    val collectionCount: Int = 0,
    val wantCount: Int = 0,
    val facets: Facets = Facets(emptyList(), emptyList(), emptyList()),
    val folders: List<FolderEntity> = emptyList(),
    val stats: LibraryStats? = null,
    val sync: SyncState = SyncState.Idle,
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val saved: SavedStateHandle,
    dao: LibraryDao,
    private val collection: CollectionRepository,
    private val outbox: app.crate.scanner.data.outbox.OutboxRepository,
    auth: app.crate.scanner.data.auth.AuthRepository,
    private val colors: CoverColors,
    scanQueue: app.crate.scanner.data.scan.ScanQueue,
) : ViewModel() {
    /** Barcodes scanned but not yet added; shown on the library's bottom bar. */
    val crateCount: StateFlow<Int> = scanQueue.count.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** Signed-out and rejected sign-ins get their own empty state instead of "no records". */
    val auth: StateFlow<app.crate.scanner.data.auth.AuthState> = auth.state

    val outboxCounts = outbox.counts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), app.crate.scanner.data.local.OutboxCounts(0, 0))
    val notices = outbox.notices.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun dismissNotice(id: Long) = viewModelScope.launch { outbox.dismissNotice(id) }

    private val scope = saved.getStateFlow("scope", Scope.Collection)
    private val view = saved.getStateFlow("view", ViewMode.Shelf)
    private val text = saved.getStateFlow("text", "")
    private val sort = saved.getStateFlow("sort", SortKey.Artist)
    private val folderId = saved.getStateFlow<Long?>("folder", null)
    private val format = saved.getStateFlow<String?>("format", null)
    private val decade = saved.getStateFlow<Int?>("decade", null)

    private val query = combine(text, sort, folderId, format, decade) { t, s, f, fm, d -> LibraryQuery(t, s, f, fm, d) }

    private val owned = dao.observeCollection().map { rows ->
        rows.map { ShelfEntry("i${it.instanceId}", it.release, it.spineArgb, it.folderId, it.rating, it.dateAdded) }
    }
    private val wanted = dao.observeWants().map { rows ->
        rows.map { ShelfEntry("w${it.release.id}", it.release, it.spineArgb, null, it.rating, it.dateAdded) }
    }

    val ui: StateFlow<LibraryUi> = combine(
        combine(owned, wanted, collection.folders) { o, w, f -> Triple(o, w, f) },
        combine(scope, view, query) { s, v, q -> Triple(s, v, q) },
        collection.stats,
        collection.sync,
    ) { (o, w, folders), (s, v, q), stats, sync ->
        val base = if (s == Scope.Collection) o else w
        // A folder filter only applies to the collection.
        val effective = if (s == Scope.Wantlist) q.copy(folderId = null) else q
        val result = applyQuery(base, effective)
        LibraryUi(
            loaded = true,
            scope = s, view = v, query = effective,
            shelves = shelves(result, s, folders.associate { it.id to it.name }),
            shown = result.size,
            totalInScope = base.size,
            collectionCount = o.size,
            wantCount = w.size,
            facets = facets(base),
            folders = folders.filter { it.id != 0L },
            stats = stats,
            sync = sync,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUi())

    fun setScope(s: Scope) { saved["scope"] = s }
    fun setView(v: ViewMode) { saved["view"] = v }
    fun setText(t: String) { saved["text"] = t }
    fun setSort(s: SortKey) { saved["sort"] = s }
    fun setFolder(id: Long?) { saved["folder"] = id }
    fun setFormat(f: String?) { saved["format"] = f }
    fun setDecade(d: Int?) { saved["decade"] = d }
    fun clearFilters() { saved["folder"] = null; saved["format"] = null; saved["decade"] = null }

    fun refresh() = collection.fullPull()

    fun ensureColor(id: Long, url: String) {
        viewModelScope.launch { colors.ensure(id, url) }
    }
}
