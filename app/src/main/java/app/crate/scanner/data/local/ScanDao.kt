package app.crate.scanner.data.local

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * One barcode in the crate, written the moment it is read. [code] is the canonical form from
 * Barcode.normalize, so a UPC-A and its EAN-13 are one row. [copies] > 1 means "I own several".
 */
@Entity(tableName = "scan", indices = [Index(value = ["code"], unique = true)])
data class ScanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val code: String,
    val raw: String,
    val symbology: String,
    val copies: Int = 1,
    val scannedAt: Long,
    val source: String,
    /** A [ScanState] name. */
    @ColumnInfo(defaultValue = "Pending") val state: String = ScanState.Pending.name,
    /** The chosen pressing (Ready and later). */
    val releaseId: Long? = null,
    @ColumnInfo(defaultValue = "0") val matchCount: Int = 0,
    /** The user said "add another copy" although they already own this release. */
    @ColumnInfo(defaultValue = "0") val addOwned: Boolean = false,
    /** Instance ids of this release that existed before adding (comma-separated), so a retry never adds twice. */
    val baseline: String? = null,
    @ColumnInfo(defaultValue = "0") val addedCount: Int = 0,
    val error: String? = null,
) {
    val scanState: ScanState get() = runCatching { ScanState.valueOf(state) }.getOrDefault(ScanState.Pending)
}

enum class ScanState {
    /** Waiting for a Discogs lookup. */
    Pending,
    /** One pressing chosen (exactly one match, or picked by the user). */
    Ready,
    /** Several pressings share the barcode; the user picks one. */
    Choose,
    NoMatch,
    Skipped,
    /** "Add all" pressed; waiting to be sent (also while offline). */
    Queued,
    Added,
    Failed,
}

/** A candidate pressing for a scan, as Discogs search returned it. */
@Entity(
    tableName = "scan_match",
    primaryKeys = ["scanId", "releaseId"],
    foreignKeys = [ForeignKey(entity = ScanEntity::class, parentColumns = ["id"], childColumns = ["scanId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("releaseId")],
)
data class ScanMatchEntity(
    val scanId: Long,
    val releaseId: Long,
    val position: Int,
    val title: String,
    val artist: String,
    val label: String,
    val catno: String,
    val country: String,
    val year: Int,
    val format: String,
    val thumb: String,
    val coverImage: String,
)

/** One owned copy of a release and the folder it sits in, for "you already own this". */
data class OwnedCopy(val releaseId: Long, val folder: String?)

@Dao
interface ScanDao {
    @Insert
    suspend fun insert(scan: ScanEntity): Long

    @Query("SELECT * FROM scan WHERE code = :code LIMIT 1")
    suspend fun byCode(code: String): ScanEntity?

    @Query("SELECT * FROM scan ORDER BY scannedAt DESC, id DESC")
    fun observeAll(): Flow<List<ScanEntity>>

    @Query("SELECT COUNT(*) FROM scan")
    fun observeCount(): Flow<Int>

    @Query("UPDATE scan SET copies = copies + 1 WHERE id = :id")
    suspend fun addCopy(id: Long)

    @Query("UPDATE scan SET copies = copies - 1 WHERE id = :id AND copies > 1")
    suspend fun removeCopy(id: Long)

    @Query("DELETE FROM scan WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM scan")
    suspend fun clear()

    @Query("SELECT * FROM scan WHERE id = :id")
    suspend fun byId(id: Long): ScanEntity?

    @Query("SELECT * FROM scan WHERE state = :state ORDER BY scannedAt, id")
    suspend fun withState(state: String): List<ScanEntity>

    @Query("SELECT COUNT(*) FROM scan WHERE state = :state")
    suspend fun countWithState(state: String): Int

    @Query("UPDATE scan SET state = :state, releaseId = :releaseId, matchCount = :matchCount, error = NULL WHERE id = :id")
    suspend fun setLookup(id: Long, state: String, releaseId: Long?, matchCount: Int)

    @Query("UPDATE scan SET state = :state, error = :error WHERE id = :id")
    suspend fun setState(id: Long, state: String, error: String? = null)

    @Query("UPDATE scan SET baseline = :baseline WHERE id = :id")
    suspend fun setBaseline(id: Long, baseline: String)

    @Query("UPDATE scan SET addedCount = :n WHERE id = :id")
    suspend fun setAddedCount(id: Long, n: Int)

    @Query("UPDATE scan SET addOwned = :on WHERE id = :id")
    suspend fun setAddOwned(id: Long, on: Boolean)

    @Query("UPDATE scan SET state = 'Ready', releaseId = :releaseId, error = NULL WHERE id = :id")
    suspend fun choose(id: Long, releaseId: Long)

    @Query("UPDATE scan SET state = 'Queued', error = NULL WHERE id IN (:ids)")
    suspend fun queue(ids: List<Long>)

    @Query("UPDATE scan SET state = 'Queued', error = NULL WHERE state = 'Failed'")
    suspend fun requeueFailed()

    @Query("DELETE FROM scan WHERE state = 'Added'")
    suspend fun clearAdded()

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun insertMatches(rows: List<ScanMatchEntity>)

    @Query("DELETE FROM scan_match WHERE scanId = :scanId")
    suspend fun deleteMatches(scanId: Long)

    @Transaction
    suspend fun saveLookup(id: Long, matches: List<ScanMatchEntity>, state: ScanState, releaseId: Long?) {
        deleteMatches(id)
        insertMatches(matches)
        setLookup(id, state.name, releaseId, matches.size)
    }

    /** A pressing found by manual search: becomes the scan's only candidate, chosen. */
    @Transaction
    suspend fun chooseManual(id: Long, match: ScanMatchEntity) {
        insertMatches(listOf(match))
        choose(id, match.releaseId)
    }

    @Query("SELECT * FROM scan_match ORDER BY scanId, position")
    fun observeMatches(): Flow<List<ScanMatchEntity>>

    @Query("SELECT i.releaseId AS releaseId, f.name AS folder FROM instance i LEFT JOIN folder f ON f.id = i.folderId")
    fun observeOwned(): Flow<List<OwnedCopy>>

    @Query("SELECT COUNT(*) FROM instance WHERE releaseId = :releaseId")
    suspend fun ownedCount(releaseId: Long): Int
}
