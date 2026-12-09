package app.crate.scanner.data.scan

import app.crate.scanner.data.auth.AuthRepository
import app.crate.scanner.data.auth.AuthState
import app.crate.scanner.data.local.ScanDao
import app.crate.scanner.data.local.ScanEntity
import app.crate.scanner.data.local.ScanMatchEntity
import app.crate.scanner.data.local.ScanState
import app.crate.scanner.data.local.SyncDao
import app.crate.scanner.data.remote.DiscogsApi
import app.crate.scanner.data.sync.CollectionRepository
import app.crate.scanner.data.sync.SyncLock
import app.crate.scanner.data.sync.toEntity
import app.crate.scanner.data.sync.toInstance
import app.crate.scanner.data.sync.toNotes
import app.crate.scanner.util.L
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

sealed interface CrateWork {
    data object Idle : CrateWork
    data class LookingUp(val done: Int, val total: Int) : CrateWork
    data class Adding(val done: Int, val total: Int) : CrateWork
    /** No connection: lookups and adds wait and run when the phone is back online. */
    data object Offline : CrateWork
    data object SignedOut : CrateWork
    data class Problem(val message: String) : CrateWork
}

enum class RunResult { Done, Retry }

/**
 * Looks up pending scans and sends queued adds, one request at a time through the rate limiter.
 * Run by CrateWorker (network constraint), so it also catches up after being offline or killed.
 */
@Singleton
class CrateProcessor @Inject constructor(
    private val api: DiscogsApi,
    private val scans: ScanDao,
    private val sync: SyncDao,
    private val collection: CollectionRepository,
    private val auth: AuthRepository,
    private val syncLock: SyncLock,
) {
    private val lock = Mutex()
    private val _work = MutableStateFlow<CrateWork>(CrateWork.Idle)
    val work: StateFlow<CrateWork> = _work.asStateFlow()

    suspend fun run(): RunResult = lock.withLock {
        // At app start the token check may still be running.
        val state = withTimeoutOrNull(20_000) { auth.state.first { it !is AuthState.Loading } }
        val user = (state as? AuthState.SignedIn)?.username
        if (user == null) {
            _work.value = if (state is AuthState.Unreachable || state == null) CrateWork.Offline else CrateWork.SignedOut
            return RunResult.Retry
        }
        try {
            lookUpPending()
            addQueued(user)
            _work.value = CrateWork.Idle
            RunResult.Done
        } catch (e: IOException) {
            L.w("Crate: offline, will retry", e)
            _work.value = CrateWork.Offline
            RunResult.Retry
        } catch (e: HttpException) {
            L.w("Crate: HTTP ${e.code()}", e)
            _work.value = if (e.code() == 401) CrateWork.SignedOut else CrateWork.Problem("Discogs answered ${e.code()}. Trying again shortly.")
            RunResult.Retry
        }
    }

    private suspend fun lookUpPending() {
        var done = 0
        while (true) {
            // Re-read each round: records scanned meanwhile join the same run.
            val pending = scans.withState(ScanState.Pending.name)
            val next = pending.firstOrNull() ?: break
            _work.value = CrateWork.LookingUp(done + 1, done + pending.size)
            lookUp(next)
            done++
        }
    }

    private suspend fun lookUp(scan: ScanEntity) {
        if (scan.isPhoto) {
            // Its candidates came from the photo; there is no barcode to look up. Back to choosing.
            scans.setLookup(scan.id, photoState(scan.matchCount, null).name, null, scan.matchCount)
            return
        }
        val b = Barcode.normalize(scan.raw, runCatching { Symbology.valueOf(scan.symbology) }.getOrDefault(Symbology.Unknown))
        if (b == null) {
            scans.saveLookup(scan.id, emptyList(), ScanState.NoMatch, null)
            return
        }
        val outcome = lookUpBarcode(b) { api.search(it) }
        val matches = outcome.matches.mapIndexed { i, r -> r.toMatch(scan.id, i) }
        scans.saveLookup(scan.id, matches, outcome.state, outcome.releaseId)
        L.d("Lookup ${scan.raw}: ${outcome.state} (${matches.size} exact of ${outcome.loose} via ${outcome.variant ?: "-"})")
    }

    /** Manual search for a record Discogs didn't find by barcode. Not queued: the user is waiting. */
    suspend fun search(scanId: Long, artist: String, title: String, catno: String): List<ScanMatchEntity> =
        releasesOf(api.search(manualQuery(artist, title, catno))).mapIndexed { i, r -> r.toMatch(scanId, i) }

    private suspend fun addQueued(user: String) {
        val queued = scans.withState(ScanState.Queued.name)
        if (queued.isEmpty()) return
        val folderId = scannerTestFolder()
        queued.forEachIndexed { i, scan ->
            _work.value = CrateWork.Adding(i + 1, queued.size)
            try {
                syncLock.mutex.withLock { addOne(user, folderId, scan) }
            } catch (e: HttpException) {
                // A refusal for this record (404, 422…) shouldn't hold up the rest; auth and limits stop the run.
                if (e.code() == 401 || e.code() == 429 || e.code() >= 500) throw e
                L.w("Add ${scan.raw} refused: HTTP ${e.code()}")
                scans.setState(scan.id, ScanState.Failed.name, "Discogs refused this one (${e.code()})")
            }
        }
        collection.refreshFolders()
    }

    private suspend fun addOne(user: String, folderId: Long, scan: ScanEntity) {
        val releaseId = scan.releaseId ?: run {
            scans.setState(scan.id, ScanState.Failed.name, "No pressing chosen")
            return
        }
        val before = copiesOf(user, releaseId).map { it.instanceId }
        val baseline = parseBaseline(scan.baseline) ?: before.toSet().also { scans.setBaseline(scan.id, it.joinToString(",")) }
        addCopies(
            copies = scan.copies,
            baseline = baseline,
            currentInstanceIds = before,
            post = { api.addToFolder(user, folderId, releaseId) },
            onProgress = { scans.setAddedCount(scan.id, it) },
        )
        // Mirror the copies as Discogs has them now, with their real instance ids.
        val items = copiesOf(user, releaseId)
        sync.upsertCopies(
            releases = items.map { it.basic.toEntity() }.distinctBy { it.id },
            instances = items.map { it.toInstance() },
            notes = items.flatMap { it.toNotes() },
        )
        scans.setState(scan.id, ScanState.Added.name)
        L.d("Added ${scan.raw} -> release $releaseId ×${scan.copies} into folder $folderId")
    }

    private suspend fun copiesOf(user: String, releaseId: Long) = try {
        api.copiesOf(user, releaseId).releases
    } catch (e: HttpException) {
        if (e.code() == 404) emptyList() else throw e
    }

    /** The only folder the app writes to for now; created on Discogs if missing (brief 0.5). */
    private suspend fun scannerTestFolder(): Long {
        sync.folders().firstOrNull { it.name == SCANNER_TEST_FOLDER }?.let { return it.id }
        collection.refreshFolders()
        sync.folders().firstOrNull { it.name == SCANNER_TEST_FOLDER }?.let { return it.id }
        L.d("Creating folder \"$SCANNER_TEST_FOLDER\" on Discogs")
        collection.createFolder(SCANNER_TEST_FOLDER)
        return sync.folders().first { it.name == SCANNER_TEST_FOLDER }.id
    }
}
