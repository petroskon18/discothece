package app.crate.scanner.data.local

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        ReleaseEntity::class, InstanceEntity::class, NoteEntity::class, FolderEntity::class,
        FieldEntity::class, WantEntity::class, SyncMetaEntity::class,
        ReleaseDetailEntity::class, CoverColorEntity::class,
    ],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class CrateDatabase : RoomDatabase() {
    abstract fun syncDao(): SyncDao
    abstract fun libraryDao(): LibraryDao
}
