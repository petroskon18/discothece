package app.crate.scanner.data.sync

import app.crate.scanner.data.local.FieldEntity
import app.crate.scanner.data.local.FolderEntity
import app.crate.scanner.data.local.InstanceEntity
import app.crate.scanner.data.local.LocalInstance
import app.crate.scanner.data.local.NoteEntity
import app.crate.scanner.data.local.ReleaseEntity
import app.crate.scanner.data.local.WantEntity
import app.crate.scanner.data.remote.CollectionItemDto
import app.crate.scanner.data.remote.FieldDto
import app.crate.scanner.data.remote.FolderDto
import app.crate.scanner.data.remote.WantDto

/** Everything a full pull read from Discogs. */
data class RemoteSnapshot(
    val folders: List<FolderDto>,
    val fields: List<FieldDto>,
    val items: List<CollectionItemDto>,
    val wants: List<WantDto>,
)

data class MergeSummary(val added: Int, val removed: Int, val changed: Int, val total: Int)

data class MergePlan(
    val releases: List<ReleaseEntity>,
    val instances: List<InstanceEntity>,
    val notes: List<NoteEntity>,
    val folders: List<FolderEntity>,
    val fields: List<FieldEntity>,
    val wants: List<WantEntity>,
    val deleteInstanceIds: List<Long>,
    val deleteReleaseIds: List<Long>,
    val summary: MergeSummary,
)

/**
 * Full-pull merge. Discogs is the source of truth (brief 5.4): every remote copy is upserted,
 * local copies Discogs no longer has are removed, and releases no copy or want refers to
 * any more are dropped. Copies are matched by instance_id, so two copies of one release stay two.
 *
 * Phase 7 adds pending outbox changes, which get replayed after this plan is applied.
 */
object Merger {
    fun plan(local: List<LocalInstance>, localReleaseIds: Set<Long>, remote: RemoteSnapshot): MergePlan {
        val localById = local.associateBy { it.instanceId }
        // Discogs pages can repeat an item if the collection changes mid-pull; last one wins.
        val items = remote.items.associateBy { it.instanceId }.values.toList()
        val remoteIds = items.mapTo(HashSet()) { it.instanceId }

        var added = 0
        var changed = 0
        for (item in items) {
            val old = localById[item.instanceId]
            when {
                old == null -> added++
                old.folderId != item.folderId || old.rating != item.rating || old.releaseId != item.id -> changed++
            }
        }
        val deleteInstances = local.map { it.instanceId }.filter { it !in remoteIds }

        val releases = (items.map { it.basic } + remote.wants.map { it.basic })
            .associateBy { it.id }
            .values
            .map { it.toEntity() }
        val keptReleaseIds = releases.mapTo(HashSet()) { it.id }

        return MergePlan(
            releases = releases,
            instances = items.map { it.toInstance() },
            notes = items.flatMap { it.toNotes() },
            folders = remote.folders.map { it.toEntity() },
            fields = remote.fields.map { it.toEntity() },
            wants = remote.wants.associateBy { it.id }.values.map { it.toEntity() },
            deleteInstanceIds = deleteInstances,
            deleteReleaseIds = localReleaseIds.filter { it !in keptReleaseIds },
            summary = MergeSummary(added, deleteInstances.size, changed, items.size),
        )
    }
}
