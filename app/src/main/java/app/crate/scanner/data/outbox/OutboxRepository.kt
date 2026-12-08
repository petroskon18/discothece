package app.crate.scanner.data.outbox

import app.crate.scanner.data.auth.AuthRepository
import app.crate.scanner.data.auth.AuthState
import app.crate.scanner.data.local.CopyEditEntity
import app.crate.scanner.data.local.NoticeEntity
import app.crate.scanner.data.local.OutboxCounts
import app.crate.scanner.data.local.OutboxDao
import app.crate.scanner.data.local.SyncDao
import app.crate.scanner.data.local.WantEditEntity
import app.crate.scanner.data.remote.DiscogsApi
import app.crate.scanner.data.remote.FolderNameBody
import app.crate.scanner.data.settings.SafetyPrefs
import app.crate.scanner.data.sync.toEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

sealed interface EditResult {
    data object Ok : EditResult
    data class Blocked(val reason: String) : EditResult
}

/**
 * Library edits. Copy and wantlist edits go through the outbox: applied to the mirror at once,
 * sent to Discogs by [OutboxSender] when there's a connection. Folder create/rename/delete need
 * Discogs to answer (new folder ids, "folder not empty"), so they run directly and need a connection.
 */
@Singleton
class OutboxRepository @Inject constructor(
    private val dao: OutboxDao,
    private val syncDao: SyncDao,
    private val api: DiscogsApi,
    private val auth: AuthRepository,
    private val safety: SafetyPrefs,
    private val scheduler: OutboxScheduler,
) {
    val counts: Flow<OutboxCounts> = dao.observeCounts()
    val notices: Flow<List<NoticeEntity>> = dao.observeNotices()

    fun copyEdits(releaseId: Long): Flow<List<CopyEditEntity>> = dao.observeCopyEdits(releaseId)
    fun wantEdit(releaseId: Long): Flow<WantEditEntity?> = dao.observeWantEdit(releaseId)

    private suspend fun testOnly() = safety.testOnly.first()

    private suspend fun folderName(id: Long) = dao.folder(id)?.name

    suspend fun edit(instanceId: Long, change: CopyChange): EditResult {
        val copy = dao.instance(instanceId) ?: return EditResult.Blocked("This copy isn't in your library any more.")
        if (testOnly()) {
            if (!isTestFolder(folderName(copy.folderId))) return blocked()
            if (change is CopyChange.Move && !isTestFolder(folderName(change.folderId))) return blocked()
        }
        if (change is CopyChange.Field) {
            val field = dao.field(change.fieldId)
            if (field != null && field.type == "dropdown" && change.value !in field.options) {
                return EditResult.Blocked("“${change.value}” isn't one of the ${field.name} options.")
            }
        }
        if (!dao.enqueue(instanceId, change, System.currentTimeMillis())) return EditResult.Blocked("This copy isn't in your library any more.")
        scheduler.kick()
        return EditResult.Ok
    }

    suspend fun setWanted(releaseId: Long, want: Boolean): EditResult {
        if (testOnly()) {
            val testFolders = dao.folders().filter { isTestFolder(it.name) }.map { it.id }
            if (testFolders.isEmpty() || dao.copiesIn(releaseId, testFolders) == 0) {
                return EditResult.Blocked("Test mode: the wantlist can only be changed for records in a “$TEST_FOLDER_PREFIX” folder.")
            }
        }
        val now = System.currentTimeMillis()
        dao.saveWantEdit(OutboxLogic.mergeWant(releaseId, want, now), now)
        scheduler.kick()
        return EditResult.Ok
    }

    suspend fun retryFailed() {
        dao.clearCopyErrors()
        dao.clearWantErrors()
        scheduler.kick()
    }

    /** Gives up on a refused change. The caller re-pulls so the library shows Discogs' values again. */
    suspend fun discardCopyEdit(instanceId: Long) = dao.deleteCopyEdit(instanceId)
    suspend fun discardWantEdit(releaseId: Long) = dao.deleteWantEdit(releaseId)

    suspend fun dismissNotice(id: Long) = dao.deleteNotice(id)

    // --- Folders: direct calls, they need a connection ---

    private fun user(): String? = (auth.state.value as? AuthState.SignedIn)?.username

    private suspend fun refreshFolders(user: String) {
        syncDao.replaceFolders(api.folders(user).folders.map { it.toEntity() })
    }

    private fun blocked() = EditResult.Blocked(
        "Test mode: only folders named “$TEST_FOLDER_PREFIX…” can be changed. You can turn this off in Settings.",
    )

    suspend fun createFolder(name: String): EditResult {
        val clean = name.trim()
        if (clean.isEmpty()) return EditResult.Blocked("Give the folder a name.")
        if (testOnly() && !isTestFolder(clean)) return blocked()
        if (dao.folders().any { it.name.equals(clean, ignoreCase = true) }) return EditResult.Blocked("There's already a folder called “$clean”.")
        return folderCall { api.createFolder(it, FolderNameBody(clean)) }
    }

    suspend fun renameFolder(id: Long, name: String): EditResult {
        val clean = name.trim()
        if (id == 0L || id == 1L) return EditResult.Blocked("Discogs doesn't allow renaming this folder.")
        if (clean.isEmpty()) return EditResult.Blocked("Give the folder a name.")
        if (testOnly() && (!isTestFolder(folderName(id)) || !isTestFolder(clean))) return blocked()
        return folderCall { api.renameFolder(it, id, FolderNameBody(clean)) }
    }

    suspend fun deleteFolder(id: Long): EditResult {
        if (id == 0L || id == 1L) return EditResult.Blocked("Discogs doesn't allow deleting this folder.")
        if (testOnly() && !isTestFolder(folderName(id))) return blocked()
        if ((dao.folder(id)?.count ?: 0) > 0) return EditResult.Blocked("Only empty folders can be deleted. Move its records out first.")
        return folderCall { api.deleteFolder(it, id) }
    }

    private suspend fun folderCall(block: suspend (String) -> Unit): EditResult {
        val user = user() ?: return EditResult.Blocked("Not signed in to Discogs.")
        return try {
            block(user)
            refreshFolders(user)
            EditResult.Ok
        } catch (e: IOException) {
            EditResult.Blocked("Couldn't reach Discogs. Folder changes need a connection.")
        } catch (e: HttpException) {
            EditResult.Blocked("Discogs said: ${discogsMessage(e)}")
        }
    }

    suspend fun notice(text: String) = dao.insertNotice(NoticeEntity(text = text, createdAt = System.currentTimeMillis()))
}

/** The "message" (or first validation detail) from a Discogs error body. */
fun discogsMessage(e: HttpException): String {
    val body = runCatching { e.response()?.errorBody()?.string() }.getOrNull().orEmpty()
    val detail = Regex("\"msg\"\\s*:\\s*\"([^\"]+)\"").find(body)?.groupValues?.get(1)
    val message = Regex("\"message\"\\s*:\\s*\"([^\"]+)\"").find(body)?.groupValues?.get(1)
    return detail ?: message?.takeUnless { it.startsWith("See ") } ?: "HTTP ${e.code()}"
}
