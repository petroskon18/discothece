package app.crate.scanner.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import app.crate.scanner.data.sync.MergePlan
import kotlinx.coroutines.flow.Flow

data class LocalInstance(val instanceId: Long, val releaseId: Long, val folderId: Long, val rating: Int)

data class LibraryStats(val copies: Int, val releases: Int, val wants: Int, val lastFullSyncAt: Long?, val username: String?)

@Dao
abstract class SyncDao {
    @Query("SELECT instanceId, releaseId, folderId, rating FROM instance")
    abstract suspend fun localInstances(): List<LocalInstance>

    @Query("SELECT id FROM release")
    abstract suspend fun localReleaseIds(): List<Long>

    @Query("SELECT * FROM sync_meta WHERE id = 0")
    abstract suspend fun meta(): SyncMetaEntity?

    @Query(
        """SELECT (SELECT COUNT(*) FROM instance) AS copies,
                  (SELECT COUNT(DISTINCT releaseId) FROM instance) AS releases,
                  (SELECT COUNT(*) FROM want) AS wants,
                  (SELECT lastFullSyncAt FROM sync_meta WHERE id = 0) AS lastFullSyncAt,
                  (SELECT username FROM sync_meta WHERE id = 0) AS username""",
    )
    abstract fun observeStats(): Flow<LibraryStats>

    @Query("SELECT * FROM folder")
    abstract suspend fun folders(): List<FolderEntity>

    /** Mirrors the copies of one release after adding it (instance ids from Discogs). */
    @Transaction
    open suspend fun upsertCopies(releases: List<ReleaseEntity>, instances: List<InstanceEntity>, notes: List<NoteEntity>) {
        upsertReleases(releases)
        upsertInstances(instances)
        insertNotes(notes)
    }

    @Query("SELECT * FROM folder ORDER BY CASE id WHEN 0 THEN 0 WHEN 1 THEN 2 ELSE 1 END, name COLLATE NOCASE")
    abstract fun observeFolders(): Flow<List<FolderEntity>>

    @Upsert abstract suspend fun upsertReleases(rows: List<ReleaseEntity>)
    @Upsert abstract suspend fun upsertInstances(rows: List<InstanceEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertNotes(rows: List<NoteEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertFolders(rows: List<FolderEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertFields(rows: List<FieldEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertWants(rows: List<WantEntity>)
    @Upsert abstract suspend fun upsertMeta(meta: SyncMetaEntity)

    @Query("DELETE FROM instance WHERE instanceId IN (:ids)") abstract suspend fun deleteInstances(ids: List<Long>)
    @Query("DELETE FROM release WHERE id IN (:ids)") abstract suspend fun deleteReleases(ids: List<Long>)
    @Query("DELETE FROM instance_note") abstract suspend fun clearNotes()
    @Query("DELETE FROM folder") abstract suspend fun clearFolders()
    @Query("DELETE FROM field") abstract suspend fun clearFields()
    @Query("DELETE FROM want") abstract suspend fun clearWants()

    /** Replaces the folder list only (after creating/renaming a folder). */
    @Transaction
    open suspend fun replaceFolders(rows: List<FolderEntity>) {
        clearFolders()
        insertFolders(rows)
    }

    /** Applies a full-pull [MergePlan] atomically: the library is never half-updated. */
    @Transaction
    open suspend fun apply(plan: MergePlan, username: String, now: Long) {
        upsertReleases(plan.releases)
        upsertInstances(plan.instances)
        plan.deleteInstanceIds.chunked(500).forEach { deleteInstances(it) }
        clearNotes(); insertNotes(plan.notes)
        clearFolders(); insertFolders(plan.folders)
        clearFields(); insertFields(plan.fields)
        clearWants(); insertWants(plan.wants)
        plan.deleteReleaseIds.chunked(500).forEach { deleteReleases(it) }
        upsertMeta(SyncMetaEntity(username = username, lastFullSyncAt = now))
    }
}
