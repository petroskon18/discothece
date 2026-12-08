package app.crate.scanner.data.local

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        ReleaseEntity::class, InstanceEntity::class, NoteEntity::class, FolderEntity::class,
        FieldEntity::class, WantEntity::class, SyncMetaEntity::class,
        ReleaseDetailEntity::class, CoverColorEntity::class, ScanEntity::class, ScanMatchEntity::class,
        CopyEditEntity::class, WantEditEntity::class, NoticeEntity::class,
    ],
    version = 5,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
    ],
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class CrateDatabase : RoomDatabase() {
    abstract fun syncDao(): SyncDao
    abstract fun libraryDao(): LibraryDao
    abstract fun scanDao(): ScanDao
    abstract fun outboxDao(): OutboxDao
}
