package app.crate.scanner.data.outbox

import app.crate.scanner.data.local.CopyEditEntity
import app.crate.scanner.data.local.WantEditEntity

/** One edit to one owned copy, as the user made it. */
sealed interface CopyChange {
    data class Move(val folderId: Long) : CopyChange
    data class Rate(val rating: Int) : CopyChange
    data class Field(val fieldId: Long, val value: String) : CopyChange
    data object Remove : CopyChange
}

/** Names of the folders that count as test folders while the safety switch is on (brief 0.5). */
const val TEST_FOLDER_PREFIX = "Scanner Test"

fun isTestFolder(name: String?): Boolean = name != null && name.startsWith(TEST_FOLDER_PREFIX)

/**
 * Pure outbox rules. Rows hold the state the user wants, so merging and "what's left after a send"
 * are small functions that are easy to test (brief section 2: tests for the sync/merge logic).
 */
object OutboxLogic {
    /**
     * Folds [change] into the copy's pending row. [currentFolderId] is where the copy is on Discogs
     * when there is no pending row yet (the local mirror equals Discogs then).
     */
    fun merge(
        existing: CopyEditEntity?,
        instanceId: Long,
        releaseId: Long,
        currentFolderId: Long,
        change: CopyChange,
        now: Long,
    ): CopyEditEntity {
        val base = existing ?: CopyEditEntity(instanceId, releaseId, remoteFolderId = currentFolderId, createdAt = now)
        val next = when (change) {
            // Kept even when it points back at remoteFolderId: a move already in flight may land
            // after this, and the copy must end up where the user put it last.
            is CopyChange.Move -> base.copy(folderId = change.folderId)
            is CopyChange.Rate -> base.copy(rating = change.rating.coerceIn(0, 5))
            is CopyChange.Field -> base.copy(fields = base.fields + (change.fieldId to change.value))
            CopyChange.Remove -> base.copy(remove = true, folderId = null, rating = null, fields = emptyMap())
        }
        return next.copy(error = null)
    }

    /** The same change as a row on its own, for mirroring just that edit locally. */
    fun asRow(instanceId: Long, releaseId: Long, folderId: Long, change: CopyChange, now: Long): CopyEditEntity =
        merge(null, instanceId, releaseId, folderId, change, now)

    /** What a send of this row should do: a move/rate POST, then field POSTs, or a DELETE. */
    data class SendPlan(val delete: Boolean, val moveTo: Long?, val rating: Int?, val fields: Map<Long, String>) {
        val instancePost: Boolean get() = moveTo != null || rating != null
        val isEmpty: Boolean get() = !delete && !instancePost && fields.isEmpty()
    }

    fun plan(row: CopyEditEntity): SendPlan =
        if (row.remove) SendPlan(true, null, null, emptyMap())
        else SendPlan(false, row.folderId?.takeIf { it != row.remoteFolderId }, row.rating, row.fields)

    fun isDone(row: CopyEditEntity): Boolean =
        !row.remove && (row.folderId == null || row.folderId == row.remoteFolderId) && row.rating == null && row.fields.isEmpty()

    /**
     * After Discogs confirmed a move and/or rating: the copy now lives in [sentFolder]. Anything the
     * user changed again meanwhile stays pending. Returns null when nothing is left to send.
     */
    fun afterInstancePost(current: CopyEditEntity, sentFolder: Long?, sentRating: Int?): CopyEditEntity? {
        val remote = sentFolder ?: current.remoteFolderId
        val next = current.copy(
            remoteFolderId = remote,
            folderId = current.folderId?.takeIf { it != remote },
            rating = current.rating?.takeIf { sentRating == null || it != sentRating },
        )
        return next.takeUnless { isDone(it) }
    }

    fun afterField(current: CopyEditEntity, fieldId: Long, sentValue: String): CopyEditEntity? {
        val next = if (current.fields[fieldId] == sentValue) current.copy(fields = current.fields - fieldId) else current
        return next.takeUnless { isDone(it) }
    }

    /** Adding then removing (or the reverse) before either is sent still sends the last one: it's idempotent. */
    fun mergeWant(releaseId: Long, want: Boolean, now: Long) = WantEditEntity(releaseId, want, now)

    /** After a full pull: what to do with a pending copy row, given where Discogs has the copy now (null = gone). */
    sealed interface Replay {
        data class Keep(val row: CopyEditEntity) : Replay
        /** The copy is gone on Discogs; drop the change and tell the user (brief 5.4). */
        data object Gone : Replay
        /** Nothing left to do (e.g. a removal Discogs already reflects). */
        data object Drop : Replay
    }

    fun replay(row: CopyEditEntity, remoteFolderNow: Long?): Replay = when {
        remoteFolderNow == null && row.remove -> Replay.Drop
        remoteFolderNow == null -> Replay.Gone
        else -> row.copy(remoteFolderId = remoteFolderNow).let { if (isDone(it)) Replay.Drop else Replay.Keep(it) }
    }
}

/** How a failed request is handled: try again later, give up on it (target gone), or wait for the user. */
enum class Failure { Retry, Gone, Refused }

fun classifyHttp(code: Int): Failure = when {
    code == 404 -> Failure.Gone
    code == 401 || code == 408 || code == 429 || code >= 500 -> Failure.Retry
    else -> Failure.Refused
}
