package app.crate.scanner.data.local

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** One owned copy, with its release and spine colour. */
data class CollectionRow(
    @Embedded val release: ReleaseEntity,
    val instanceId: Long,
    val folderId: Long,
    val rating: Int,
    val dateAdded: Long?,
    val spineArgb: Int?,
)

/** One wantlist entry, with its release and spine colour. */
data class WantRow(
    @Embedded val release: ReleaseEntity,
    val rating: Int,
    val dateAdded: Long?,
    val notes: String,
    val spineArgb: Int?,
)

data class CopyRow(val instanceId: Long, val folderId: Long, val folderName: String?, val rating: Int, val dateAdded: Long?)

data class CopyNoteRow(val instanceId: Long, val fieldName: String, val value: String)

/** A release with the shelf colour sampled from its cover, if known yet. */
data class ShelfItem(
    @Embedded val release: ReleaseEntity,
    val spineArgb: Int?,
)

@Dao
interface LibraryDao {
    @Query(
        """SELECT r.*, i.instanceId, i.folderId, i.rating, i.dateAdded, c.argb AS spineArgb
           FROM instance i JOIN release r ON r.id = i.releaseId
           LEFT JOIN cover_color c ON c.releaseId = r.id AND c.sourceUrl = r.coverImage""",
    )
    fun observeCollection(): Flow<List<CollectionRow>>

    @Query(
        """SELECT r.*, w.rating, w.dateAdded, w.notes, c.argb AS spineArgb
           FROM want w JOIN release r ON r.id = w.releaseId
           LEFT JOIN cover_color c ON c.releaseId = r.id AND c.sourceUrl = r.coverImage""",
    )
    fun observeWants(): Flow<List<WantRow>>

    @Query(
        """SELECT i.instanceId, i.folderId, f.name AS folderName, i.rating, i.dateAdded
           FROM instance i LEFT JOIN folder f ON f.id = i.folderId
           WHERE i.releaseId = :id ORDER BY i.dateAdded""",
    )
    fun observeCopies(id: Long): Flow<List<CopyRow>>

    @Query(
        """SELECT n.instanceId, fl.name AS fieldName, n.value FROM instance_note n
           JOIN field fl ON fl.id = n.fieldId
           JOIN instance i ON i.instanceId = n.instanceId
           WHERE i.releaseId = :id AND n.value != '' ORDER BY fl.position""",
    )
    fun observeCopyNotes(id: Long): Flow<List<CopyNoteRow>>

    /** Every custom-field value on the copies of one release, empty ones included (for editing). */
    @Query(
        """SELECT n.* FROM instance_note n JOIN instance i ON i.instanceId = n.instanceId
           WHERE i.releaseId = :id""",
    )
    fun observeNotes(id: Long): Flow<List<NoteEntity>>

    @Query("SELECT * FROM field ORDER BY position")
    fun observeFields(): Flow<List<FieldEntity>>

    @Query("SELECT * FROM want WHERE releaseId = :id")
    fun observeWant(id: Long): Flow<WantEntity?>

    // --- Debug test copies (negative instance ids, local only; a full pull removes them) ---
    @Query("SELECT releaseId FROM want ORDER BY releaseId")
    suspend fun wantReleaseIds(): List<Long>

    @Query("SELECT * FROM folder WHERE id != 0")
    suspend fun realFolders(): List<FolderEntity>

    @Query("SELECT * FROM field ORDER BY position")
    suspend fun fields(): List<FieldEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertInstances(rows: List<InstanceEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNotes(rows: List<NoteEntity>)

    @Query("DELETE FROM instance_note WHERE instanceId < 0")
    suspend fun deleteSeededNotes()

    @Query("DELETE FROM instance WHERE instanceId < 0")
    suspend fun deleteSeededInstances()

    @Query(
        """SELECT r.*, c.argb AS spineArgb FROM want w
           JOIN release r ON r.id = w.releaseId
           LEFT JOIN cover_color c ON c.releaseId = r.id AND c.sourceUrl = r.coverImage
           ORDER BY r.artistSort, r.year, r.title""",
    )
    fun observeWantShelf(): Flow<List<ShelfItem>>

    @Query(
        """SELECT r.*, c.argb AS spineArgb FROM release r
           LEFT JOIN cover_color c ON c.releaseId = r.id AND c.sourceUrl = r.coverImage
           WHERE r.id = :id""",
    )
    fun observeShelfItem(id: Long): Flow<ShelfItem?>

    @Query("SELECT * FROM release_detail WHERE id = :id")
    fun observeDetail(id: Long): Flow<ReleaseDetailEntity?>

    @Query("SELECT fetchedAt FROM release_detail WHERE id = :id")
    suspend fun detailFetchedAt(id: Long): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDetail(row: ReleaseDetailEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCoverColor(row: CoverColorEntity)
}
