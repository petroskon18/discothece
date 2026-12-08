package app.crate.scanner.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
data class LabelRef(val id: Long, val name: String, val catno: String)

@Serializable
data class FormatRef(val name: String, val qty: Int, val descriptions: List<String>, val text: String?)

/** A Discogs release (the pressing), shared by every copy of it and by the wantlist. */
@Entity(tableName = "release")
data class ReleaseEntity(
    @PrimaryKey val id: Long,
    val title: String,
    /** Display artist, e.g. "Simon & Garfunkel" (Discogs "(2)" suffixes removed). */
    val artist: String,
    /** Lowercase, leading "the " removed, for shelf order. */
    val artistSort: String,
    val year: Int,
    val thumb: String,
    val coverImage: String,
    val labels: List<LabelRef>,
    val formats: List<FormatRef>,
    /** e.g. "2×LP, Album, RE". */
    val formatSummary: String,
    val genres: List<String>,
    val styles: List<String>,
)

/** One owned copy. A release can have several (brief 5.4: identify copies by instance_id). */
@Entity(
    tableName = "instance",
    indices = [Index("releaseId"), Index("folderId"), Index("dateAdded")],
)
data class InstanceEntity(
    @PrimaryKey val instanceId: Long,
    val releaseId: Long,
    val folderId: Long,
    val rating: Int,
    /** Epoch millis, null if Discogs didn't send it. */
    val dateAdded: Long?,
)

/** Value of a custom collection field (media condition, sleeve condition, notes…) on one copy. */
@Entity(tableName = "instance_note", primaryKeys = ["instanceId", "fieldId"], indices = [Index("fieldId")])
data class NoteEntity(val instanceId: Long, val fieldId: Long, val value: String)

@Entity(tableName = "folder")
data class FolderEntity(@PrimaryKey val id: Long, val name: String, val count: Int)

@Entity(tableName = "field")
data class FieldEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val type: String,
    val options: List<String>,
    val position: Int,
    val isPublic: Boolean,
    val lines: Int?,
)

@Entity(tableName = "want")
data class WantEntity(
    @PrimaryKey val releaseId: Long,
    val rating: Int,
    val notes: String,
    val dateAdded: Long?,
)

/** Single row (id = 0) describing the last sync. */
@Entity(tableName = "sync_meta")
data class SyncMetaEntity(
    @PrimaryKey val id: Int = 0,
    val username: String?,
    val lastFullSyncAt: Long?,
)

/** Cached `GET /releases/{id}` response (tracklist, credits, notes), as JSON. */
@Entity(tableName = "release_detail")
data class ReleaseDetailEntity(@PrimaryKey val id: Long, val json: String, val fetchedAt: Long)

/** Spine colour sampled from a cover. Recomputed if the cover URL changes. */
@Entity(tableName = "cover_color")
data class CoverColorEntity(@PrimaryKey val releaseId: Long, val sourceUrl: String, val argb: Int)
