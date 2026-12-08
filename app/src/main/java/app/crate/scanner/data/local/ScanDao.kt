package app.crate.scanner.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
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
)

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
}
