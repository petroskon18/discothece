package app.crate.scanner.data.local

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** A release with the shelf colour sampled from its cover, if known yet. */
data class ShelfItem(
    @Embedded val release: ReleaseEntity,
    val spineArgb: Int?,
)

@Dao
interface LibraryDao {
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
