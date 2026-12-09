package app.crate.scanner.ui.scan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crate.scanner.data.local.ScanDao
import app.crate.scanner.data.local.ScanEntity
import app.crate.scanner.data.local.ScanMatchEntity
import app.crate.scanner.data.local.ScanState
import app.crate.scanner.data.scan.CrateProcessor
import app.crate.scanner.data.scan.CrateScheduler
import app.crate.scanner.data.scan.CrateWork
import app.crate.scanner.data.scan.ScanQueue
import app.crate.scanner.data.scan.ScanResult
import app.crate.scanner.data.scan.ScanSource
import app.crate.scanner.util.L
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import app.crate.scanner.data.scan.isPhoto
import app.crate.scanner.data.scan.photoState
import javax.inject.Inject

data class CrateItem(
    val scan: ScanEntity,
    val matches: List<ScanMatchEntity>,
    /** Folder of each copy you already own of the chosen pressing (null name = unknown folder). */
    val ownedIn: List<String?>,
    /** Candidate pressings you already own, for the picker. */
    val ownedCandidates: Set<Long>,
) {
    val state: ScanState get() = scan.scanState
    val chosen: ScanMatchEntity? get() = matches.firstOrNull { it.releaseId == scan.releaseId }
    val owned: Boolean get() = ownedIn.isNotEmpty()
    /** Goes in "Add all": ready, and not a duplicate unless the user asked for another copy. */
    val addable: Boolean get() = state == ScanState.Ready && (!owned || scan.addOwned)
}

data class CrateUi(
    val loaded: Boolean = false,
    val items: List<CrateItem> = emptyList(),
    val work: CrateWork = CrateWork.Idle,
) {
    fun count(s: ScanState) = items.count { it.state == s }
    val addable: List<CrateItem> get() = items.filter { it.addable }
    val copies: Int get() = items.sumOf { it.scan.copies }
}

data class SearchSheet(
    val scanId: Long,
    val loading: Boolean = false,
    val results: List<ScanMatchEntity>? = null,
    val error: String? = null,
)

/** Everything the crate screen can ask for; the view model implements it, UI tests use a fake. */
interface CrateActions {
    fun addCopy(id: Long)
    fun removeCopy(id: Long)
    fun remove(id: Long)
    fun clear()
    fun clearAdded()
    fun choose(scanId: Long, releaseId: Long)
    fun skip(scanId: Long)
    fun addAnotherCopy(scanId: Long)
    fun lookUpAgain(scanId: Long)
    fun addAll()
    fun retryFailed()
    fun type(text: String, onSaved: () -> Unit)
    fun openSearch(scanId: Long)
    fun closeSearch()
    fun runSearch(artist: String, title: String, catno: String)
    fun chooseFromSearch(match: ScanMatchEntity)
}

@HiltViewModel
class CrateViewModel @Inject constructor(
    private val queue: ScanQueue,
    private val dao: ScanDao,
    private val processor: CrateProcessor,
    private val scheduler: CrateScheduler,
) : ViewModel(), CrateActions {

    val ui: StateFlow<CrateUi> = combine(queue.scans, dao.observeMatches(), dao.observeOwned(), processor.work) { scans, matches, owned, work ->
        val byScan = matches.groupBy { it.scanId }
        val ownedBy = owned.groupBy({ it.releaseId }, { it.folder })
        CrateUi(
            loaded = true,
            items = scans.map { s ->
                val m = byScan[s.id].orEmpty()
                CrateItem(
                    scan = s,
                    matches = m,
                    ownedIn = s.releaseId?.let { ownedBy[it] }.orEmpty(),
                    ownedCandidates = m.map { it.releaseId }.filter { it in ownedBy }.toSet(),
                )
            },
            work = work,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CrateUi())

    private val _typedMessage = MutableStateFlow<String?>(null)
    val typedMessage = _typedMessage.asStateFlow()

    private val _search = MutableStateFlow<SearchSheet?>(null)
    val search = _search.asStateFlow()

    init {
        // Opening the crate is a good moment to catch up (e.g. back online).
        scheduler.kick()
    }

    override fun addCopy(id: Long) { viewModelScope.launch { queue.addCopy(id) } }
    override fun removeCopy(id: Long) { viewModelScope.launch { queue.removeCopy(id) } }
    override fun remove(id: Long) { viewModelScope.launch { queue.remove(id) } }
    override fun clear() { viewModelScope.launch { queue.clear() } }
    override fun clearAdded() { viewModelScope.launch { dao.clearAdded() } }

    override fun choose(scanId: Long, releaseId: Long) { viewModelScope.launch { dao.choose(scanId, releaseId) } }
    override fun skip(scanId: Long) { viewModelScope.launch { dao.setState(scanId, ScanState.Skipped.name) } }
    override fun addAnotherCopy(scanId: Long) { viewModelScope.launch { dao.setAddOwned(scanId, true) } }

    /** Undo a skip, or try a barcode that wasn't found again. */
    override fun lookUpAgain(scanId: Long) {
        viewModelScope.launch {
            val scan = dao.byId(scanId) ?: return@launch
            if (scan.isPhoto) {
                // No barcode to look up: undoing a skip puts its photo candidates back to choose from.
                dao.setLookup(scanId, photoState(scan.matchCount, null).name, null, scan.matchCount)
                return@launch
            }
            dao.setLookup(scanId, ScanState.Pending.name, null, 0)
            scheduler.kick()
        }
    }

    override fun addAll() {
        viewModelScope.launch {
            val ids = ui.value.addable.map { it.scan.id }
            if (ids.isEmpty()) return@launch
            dao.queue(ids)
            L.d("Add all: ${ids.size} queued")
            scheduler.kick()
        }
    }

    override fun retryFailed() {
        viewModelScope.launch { dao.requeueFailed(); scheduler.kick() }
    }

    override fun type(text: String, onSaved: () -> Unit) {
        viewModelScope.launch {
            _typedMessage.value = when (queue.record(text, source = ScanSource.Typed)) {
                is ScanResult.Added -> { onSaved(); null }
                is ScanResult.AlreadyInCrate -> "Already in the crate"
                is ScanResult.NotABarcode -> "A barcode has 8, 12 or 13 digits"
                ScanResult.Repeat -> null
            }
        }
    }

    override fun openSearch(scanId: Long) { _search.value = SearchSheet(scanId) }
    override fun closeSearch() { _search.value = null }

    override fun runSearch(artist: String, title: String, catno: String) {
        val sheet = _search.value ?: return
        if (artist.isBlank() && title.isBlank() && catno.isBlank()) return
        _search.value = sheet.copy(loading = true, error = null)
        viewModelScope.launch {
            _search.value = try {
                sheet.copy(loading = false, results = processor.search(sheet.scanId, artist, title, catno))
            } catch (e: Exception) {
                L.w("Manual search failed", e)
                sheet.copy(loading = false, error = "Couldn't reach Discogs. Try again when you're online.")
            }
        }
    }

    override fun chooseFromSearch(match: ScanMatchEntity) {
        viewModelScope.launch {
            dao.chooseManual(match.scanId, match.copy(position = 0))
            _search.value = null
        }
    }
}
