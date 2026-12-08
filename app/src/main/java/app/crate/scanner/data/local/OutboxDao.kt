package app.crate.scanner.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import app.crate.scanner.data.outbox.CopyChange
import app.crate.scanner.data.outbox.OutboxLogic
import kotlinx.coroutines.flow.Flow

/**
 * Outbox row for one copy: the state the user wants it in, not a list of steps (brief 5.4).
 * Several edits to one copy fold into one row, so nothing is sent twice and order can't go wrong.
 */
@Entity(tableName = "copy_edit")
data class CopyEditEntity(
    @PrimaryKey val instanceId: Long,
    val releaseId: Long,
    /** The folder the copy is in on Discogs right now (part of every instance URL). */
    val remoteFolderId: Long,
    /** Move to this folder; null = leave it where it is. */
    val folderId: Long? = null,
    /** Set this rating (0 clears it); null = unchanged. */
    val rating: Int? = null,
    /** Custom field id → new value. */
    val fields: Map<Long, String> = emptyMap(),
    /** Remove the copy from the collection. Overrides everything else. */
    val remove: Boolean = false,
    val createdAt: Long,
    /** Discogs refused the change (4xx other than 404); waits for Retry or Discard. */
    val error: String? = null,
)

/** Outbox row for one wantlist entry: [want] = true to add it, false to remove it. */
@Entity(tableName = "want_edit")
data class WantEditEntity(
    @PrimaryKey val releaseId: Long,
    val want: Boolean,
    val createdAt: Long,
    val error: String? = null,
)

/** Something the user should know about a change that couldn't be applied (brief 5.4). */
@Entity(tableName = "notice")
data class NoticeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val createdAt: Long,
)

data class InstanceRef(val instanceId: Long, val releaseId: Long, val folderId: Long, val rating: Int)

data class PendingTitle(val instanceId: Long, val title: String)

data class OutboxCounts(val pending: Int, val failed: Int)

@Dao
abstract class OutboxDao {
    // --- Outbox rows ---
    @Query("SELECT * FROM copy_edit WHERE instanceId = :id") abstract suspend fun copyEdit(id: Long): CopyEditEntity?
    @Query("SELECT * FROM copy_edit ORDER BY createdAt") abstract suspend fun copyEdits(): List<CopyEditEntity>
    @Query("SELECT * FROM copy_edit WHERE error IS NULL ORDER BY createdAt") abstract suspend fun sendableCopyEdits(): List<CopyEditEntity>
    @Upsert abstract suspend fun upsertCopyEdit(row: CopyEditEntity)
    @Query("DELETE FROM copy_edit WHERE instanceId = :id") abstract suspend fun deleteCopyEdit(id: Long)
    @Query("UPDATE copy_edit SET error = :error WHERE instanceId = :id") abstract suspend fun setCopyError(id: Long, error: String?)

    @Query("SELECT * FROM want_edit WHERE releaseId = :id") abstract suspend fun wantEdit(id: Long): WantEditEntity?
    @Query("SELECT * FROM want_edit ORDER BY createdAt") abstract suspend fun wantEdits(): List<WantEditEntity>
    @Query("SELECT * FROM want_edit WHERE error IS NULL ORDER BY createdAt") abstract suspend fun sendableWantEdits(): List<WantEditEntity>
    @Upsert abstract suspend fun upsertWantEdit(row: WantEditEntity)
    @Query("DELETE FROM want_edit WHERE releaseId = :id") abstract suspend fun deleteWantEdit(id: Long)
    @Query("UPDATE want_edit SET error = :error WHERE releaseId = :id") abstract suspend fun setWantError(id: Long, error: String?)

    @Query("UPDATE copy_edit SET error = NULL") abstract suspend fun clearCopyErrors()
    @Query("UPDATE want_edit SET error = NULL") abstract suspend fun clearWantErrors()

    @Query("SELECT * FROM copy_edit WHERE releaseId = :releaseId") abstract fun observeCopyEdits(releaseId: Long): Flow<List<CopyEditEntity>>
    @Query("SELECT * FROM want_edit WHERE releaseId = :releaseId") abstract fun observeWantEdit(releaseId: Long): Flow<WantEditEntity?>

    @Query(
        """SELECT (SELECT COUNT(*) FROM copy_edit WHERE error IS NULL) + (SELECT COUNT(*) FROM want_edit WHERE error IS NULL) AS pending,
                  (SELECT COUNT(*) FROM copy_edit WHERE error IS NOT NULL) + (SELECT COUNT(*) FROM want_edit WHERE error IS NOT NULL) AS failed""",
    )
    abstract fun observeCounts(): Flow<OutboxCounts>

    /** Reads the row, lets [change] rewrite it (null = delete), all in one transaction. */
    @Transaction
    open suspend fun updateCopyEdit(id: Long, change: (CopyEditEntity) -> CopyEditEntity?) {
        val row = copyEdit(id) ?: return
        val next = change(row)
        if (next == null) deleteCopyEdit(id) else if (next != row) upsertCopyEdit(next)
    }

    // --- Notices ---
    @Insert abstract suspend fun insertNotice(row: NoticeEntity)
    @Query("SELECT * FROM notice ORDER BY createdAt DESC") abstract fun observeNotices(): Flow<List<NoticeEntity>>
    @Query("DELETE FROM notice WHERE id = :id") abstract suspend fun deleteNotice(id: Long)

    // --- The local mirror, changed right away so the app shows the edit before Discogs confirms it ---
    @Query("SELECT instanceId, releaseId, folderId, rating FROM instance WHERE instanceId = :id") abstract suspend fun instance(id: Long): InstanceRef?
    @Query("UPDATE instance SET folderId = :folderId WHERE instanceId = :id") abstract suspend fun setInstanceFolder(id: Long, folderId: Long)
    /** Discogs keeps one rating per release, shared by every copy of it. */
    @Query("UPDATE instance SET rating = :rating WHERE releaseId = :releaseId") abstract suspend fun setReleaseRating(releaseId: Long, rating: Int)
    @Query("DELETE FROM instance WHERE instanceId = :id") abstract suspend fun deleteInstance(id: Long)
    @Query("DELETE FROM instance_note WHERE instanceId = :id") abstract suspend fun deleteNotes(id: Long)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun upsertNote(row: NoteEntity)
    @Query("UPDATE folder SET count = MAX(0, count + :delta) WHERE id = :id") abstract suspend fun adjustFolderCount(id: Long, delta: Int)
    @Query("SELECT * FROM folder WHERE id = :id") abstract suspend fun folder(id: Long): FolderEntity?
    @Query("SELECT * FROM folder") abstract suspend fun folders(): List<FolderEntity>
    @Query("SELECT * FROM field WHERE id = :id") abstract suspend fun field(id: Long): FieldEntity?
    @Query("SELECT COUNT(*) FROM instance WHERE releaseId = :releaseId AND folderId IN (:folderIds)")
    abstract suspend fun copiesIn(releaseId: Long, folderIds: List<Long>): Int
    @Query("SELECT title FROM release WHERE id = :id") abstract suspend fun releaseTitle(id: Long): String?
    @Query("SELECT COUNT(*) FROM release WHERE id = :id") abstract suspend fun releaseExists(id: Long): Int
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun insertWant(row: WantEntity)
    @Query("DELETE FROM want WHERE releaseId = :id") abstract suspend fun deleteWant(id: Long)

    /** Mirrors a copy's desired state locally: moves, rating, fields, or removal. */
    @Transaction
    open suspend fun applyLocally(row: CopyEditEntity) {
        val current = instance(row.instanceId) ?: return
        if (row.remove) {
            deleteNotes(row.instanceId)
            deleteInstance(row.instanceId)
            adjustFolderCount(current.folderId, -1)
            return
        }
        row.folderId?.takeIf { it != current.folderId }?.let { to ->
            setInstanceFolder(row.instanceId, to)
            adjustFolderCount(current.folderId, -1)
            adjustFolderCount(to, +1)
        }
        row.rating?.let { setReleaseRating(current.releaseId, it) }
        row.fields.forEach { (fieldId, value) -> upsertNote(NoteEntity(row.instanceId, fieldId, value)) }
    }

    /**
     * Folds [change] into the copy's outbox row and mirrors it locally, in one transaction so a
     * send finishing at the same moment can't lose either. False if the copy isn't here any more.
     */
    @Transaction
    open suspend fun enqueue(instanceId: Long, change: CopyChange, now: Long): Boolean {
        val inst = instance(instanceId) ?: return false
        upsertCopyEdit(OutboxLogic.merge(copyEdit(instanceId), instanceId, inst.releaseId, inst.folderId, change, now))
        applyLocally(OutboxLogic.asRow(instanceId, inst.releaseId, inst.folderId, change, now))
        return true
    }

    /**
     * After a full pull overwrote the mirror with Discogs: re-apply what's still pending, take each
     * copy's real folder from Discogs, and drop changes whose copy is gone. Returns the dropped rows.
     */
    @Transaction
    open suspend fun replay(remoteFolders: Map<Long, Long>): List<CopyEditEntity> {
        val gone = mutableListOf<CopyEditEntity>()
        for (row in copyEdits()) {
            when (val r = OutboxLogic.replay(row, remoteFolders[row.instanceId])) {
                is OutboxLogic.Replay.Keep -> { upsertCopyEdit(r.row); applyLocally(r.row) }
                OutboxLogic.Replay.Drop -> deleteCopyEdit(row.instanceId)
                OutboxLogic.Replay.Gone -> { deleteCopyEdit(row.instanceId); gone += row }
            }
        }
        wantEdits().forEach { applyWantLocally(it, it.createdAt) }
        return gone
    }

    @Query("SELECT c.instanceId, r.title FROM copy_edit c JOIN release r ON r.id = c.releaseId")
    abstract suspend fun pendingTitles(): List<PendingTitle>

    @Query("DELETE FROM want_edit WHERE releaseId = :id AND want = :want AND createdAt = :createdAt")
    abstract suspend fun deleteWantEditIfUnchanged(id: Long, want: Boolean, createdAt: Long)

    @Transaction
    open suspend fun saveWantEdit(row: WantEditEntity, dateAdded: Long) {
        upsertWantEdit(row)
        applyWantLocally(row, dateAdded)
    }

    open suspend fun applyWantLocally(row: WantEditEntity, dateAdded: Long) {
        if (row.want) {
            if (releaseExists(row.releaseId) > 0) insertWant(WantEntity(row.releaseId, 0, "", dateAdded))
        } else {
            deleteWant(row.releaseId)
        }
    }
}
