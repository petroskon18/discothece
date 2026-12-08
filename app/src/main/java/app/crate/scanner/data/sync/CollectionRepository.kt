package app.crate.scanner.data.sync

import app.crate.scanner.data.auth.AuthRepository
import app.crate.scanner.data.auth.AuthState
import app.crate.scanner.data.local.FolderEntity
import app.crate.scanner.data.local.LibraryStats
import app.crate.scanner.data.local.NoticeEntity
import app.crate.scanner.data.local.OutboxDao
import app.crate.scanner.data.outbox.OutboxScheduler
import app.crate.scanner.data.local.SyncDao
import app.crate.scanner.data.remote.DiscogsApi
import app.crate.scanner.data.remote.FolderNameBody
import app.crate.scanner.di.ApplicationScope
import app.crate.scanner.util.L
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SyncState {
    data object Idle : SyncState
    data class Running(val progress: PullProgress) : SyncState
    data class Done(val summary: MergeSummary) : SyncState
    data class Failed(val offline: Boolean) : SyncState
}

@Singleton
class CollectionRepository @Inject constructor(
    private val api: DiscogsApi,
    private val dao: SyncDao,
    private val fetcher: CollectionFetcher,
    private val auth: AuthRepository,
    private val outbox: OutboxDao,
    private val outboxScheduler: OutboxScheduler,
    private val syncLock: SyncLock,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val pullLock = Mutex()
    private val _sync = MutableStateFlow<SyncState>(SyncState.Idle)
    val sync: StateFlow<SyncState> = _sync.asStateFlow()

    val stats: Flow<LibraryStats> = dao.observeStats()
    val folders: Flow<List<FolderEntity>> = dao.observeFolders()

    init {
        // First sign-in (or a different account): pull the whole collection.
        scope.launch {
            auth.state.collect { s ->
                if (s is AuthState.SignedIn) {
                    outboxScheduler.kick()
                    val meta = dao.meta()
                    if (meta?.lastFullSyncAt == null || meta.username != s.username) fullPull()
                }
            }
        }
    }

    private fun signedInUser(): String? = (auth.state.value as? AuthState.SignedIn)?.username

    /** "Rebuild library from Discogs" (brief 5.4), pull-to-refresh and the first-login pull. */
    fun fullPull() {
        if (pullLock.isLocked || signedInUser() == null) return
        scope.launch { pullNow() }
    }

    /**
     * Pull, then replay what's still in the outbox, then reconcile (brief 5.4): Discogs' state
     * replaces the mirror, pending edits are laid back on top, and edits whose copy is gone on
     * Discogs are dropped with a notice. False if Discogs couldn't be read.
     */
    suspend fun pullNow(): Boolean {
        val user = signedInUser() ?: return false
        if (!pullLock.tryLock()) return true
        try {
            _sync.value = SyncState.Running(PullProgress(PullProgress.Stage.Folders, 0, null))
            val summary = syncLock.mutex.withLock {
                val remote = fetcher.fetchAll(user) { _sync.value = SyncState.Running(it) }
                val plan = Merger.plan(dao.localInstances(), dao.localReleaseIds().toSet(), remote)
                val titles = outbox.pendingTitles().associate { it.instanceId to it.title }
                dao.apply(plan, user, System.currentTimeMillis())
                val gone = outbox.replay(remote.items.associate { it.instanceId to it.folderId })
                val now = System.currentTimeMillis()
                gone.forEach { row ->
                    val title = titles[row.instanceId] ?: "A record"
                    outbox.insertNotice(NoticeEntity(text = "“$title” was removed on Discogs, so your change to it was dropped.", createdAt = now))
                }
                L.d("Full pull: ${plan.summary}; ${gone.size} pending change(s) dropped")
                plan.summary
            }
            _sync.value = SyncState.Done(summary)
            outboxScheduler.kick()
            return true
        } catch (e: IOException) {
            L.w("Full pull failed (network)", e)
            _sync.value = SyncState.Failed(offline = true)
        } catch (e: HttpException) {
            L.w("Full pull failed (HTTP ${e.code()})", e)
            _sync.value = SyncState.Failed(offline = false)
        } finally {
            pullLock.unlock()
        }
        return false
    }

    suspend fun refreshFolders() {
        val user = signedInUser() ?: return
        dao.replaceFolders(api.folders(user).folders.map { it.toEntity() })
    }

    suspend fun createFolder(name: String) {
        val user = signedInUser() ?: return
        api.createFolder(user, FolderNameBody(name))
        refreshFolders()
    }
}
