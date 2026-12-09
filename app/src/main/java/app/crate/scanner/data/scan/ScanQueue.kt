package app.crate.scanner.data.scan

import app.crate.scanner.data.local.ScanDao
import app.crate.scanner.data.local.ScanEntity
import app.crate.scanner.data.local.ScanState
import app.crate.scanner.data.remote.SearchResultDto
import app.crate.scanner.util.L
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

enum class ScanSource { Camera, Typed, Debug, Photo }

/** [ScanEntity.symbology] of an item that came from a label photo rather than a barcode. */
const val PHOTO = "Photo"

val ScanEntity.isPhoto: Boolean get() = symbology == PHOTO

sealed interface ScanResult {
    /** New code, saved to the crate. */
    data class Added(val scan: ScanEntity) : ScanResult
    /** Already in the crate from an earlier scan; the UI offers "+1 copy". */
    data class AlreadyInCrate(val scan: ScanEntity) : ScanResult
    /** Same code seen again within a few seconds; dropped quietly. */
    data object Repeat : ScanResult
    data class NotABarcode(val input: String) : ScanResult
}

/**
 * The crate: every scan is written to Room before anything else happens, so closing or killing
 * the app loses nothing. Lookups (Phase 6) read from here.
 */
@Singleton
class ScanQueue @Inject constructor(private val dao: ScanDao, private val scheduler: CrateScheduler) {
    private val gate = ScanGate()
    private val lock = Mutex()
    private val _events = MutableSharedFlow<ScanResult>(extraBufferCapacity = 32)

    /** Added / AlreadyInCrate / NotABarcode, for haptics and the "last scanned" line. */
    val events: SharedFlow<ScanResult> = _events

    val scans: Flow<List<ScanEntity>> = dao.observeAll()
    val count: Flow<Int> = dao.observeCount()

    suspend fun record(input: String, hint: Symbology = Symbology.Unknown, source: ScanSource): ScanResult {
        val b = Barcode.normalize(input, hint)
        if (b == null) {
            return ScanResult.NotABarcode(input).also { if (source != ScanSource.Camera) _events.tryEmit(it) }
        }
        if (source != ScanSource.Typed && gate.isRepeat(b.code)) return ScanResult.Repeat
        val result = lock.withLock {
            val existing = dao.byCode(b.code)
            if (existing != null) {
                ScanResult.AlreadyInCrate(existing)
            } else {
                val row = ScanEntity(
                    code = b.code, raw = b.raw, symbology = b.symbology.name,
                    scannedAt = System.currentTimeMillis(), source = source.name,
                )
                ScanResult.Added(row.copy(id = dao.insert(row))).also { scheduler.kick() }
            }
        }
        if (!b.checkDigitOk) L.w("Scan ${b.raw}: check digit doesn't match; kept anyway")
        L.d("Scan ${b.raw} (${b.symbology}, ${source.name}) -> ${result::class.simpleName}")
        _events.tryEmit(result)
        return result
    }

    /**
     * A label photo joins the crate with its candidates. [chosen] is the match the user tapped, so it
     * is confirmed (Ready); without one the user picks later (Choose), or searches (NoMatch). A photo is
     * never marked Ready on its own, even with a single candidate.
     */
    suspend fun recordPhoto(summary: String, matches: List<SearchResultDto>, chosen: Long?): ScanEntity {
        val state = photoState(matches.size, chosen)
        val row = ScanEntity(
            code = "photo:${System.currentTimeMillis()}:${summary.hashCode()}", raw = summary, symbology = PHOTO,
            scannedAt = System.currentTimeMillis(), source = ScanSource.Photo.name,
        )
        val saved = lock.withLock {
            val id = dao.insert(row)
            dao.saveLookup(id, matches.mapIndexed { i, r -> r.toMatch(id, i) }, state, chosen)
            row.copy(id = id, state = state.name, releaseId = chosen, matchCount = matches.size)
        }
        L.d("Photo '$summary' -> crate as $state (${matches.size} candidates)")
        _events.tryEmit(ScanResult.Added(saved))
        return saved
    }

    suspend fun addCopy(id: Long) = dao.addCopy(id)
    suspend fun removeCopy(id: Long) = dao.removeCopy(id)
    suspend fun remove(id: Long) = dao.delete(id)
    suspend fun clear() = dao.clear()
}
