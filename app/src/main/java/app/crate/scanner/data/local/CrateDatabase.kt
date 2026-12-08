package app.crate.scanner.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        ReleaseEntity::class, InstanceEntity::class, NoteEntity::class, FolderEntity::class,
        FieldEntity::class, WantEntity::class, SyncMetaEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class CrateDatabase : RoomDatabase() {
    abstract fun syncDao(): SyncDao
}
