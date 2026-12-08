package app.crate.scanner.data.sync

import app.crate.scanner.data.local.LocalInstance
import app.crate.scanner.data.remote.BasicInformationDto
import app.crate.scanner.data.remote.CollectionItemDto
import app.crate.scanner.data.remote.NoteDto
import app.crate.scanner.data.remote.WantDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MergerTest {
    private fun item(instance: Long, release: Long, folder: Long = 1, rating: Int = 0, notes: List<NoteDto> = emptyList()) =
        CollectionItemDto(release, instance, folder, rating, "2026-01-01T00:00:00+00:00", BasicInformationDto(release, "R$release"), notes)

    private fun remote(items: List<CollectionItemDto>, wants: List<WantDto> = emptyList()) =
        RemoteSnapshot(emptyList(), emptyList(), items, wants)

    @Test fun `first pull adds everything`() {
        val p = Merger.plan(emptyList(), emptySet(), remote(listOf(item(1, 10), item(2, 20))))
        assertEquals(MergeSummary(added = 2, removed = 0, changed = 0, total = 2), p.summary)
        assertEquals(2, p.instances.size)
        assertEquals(setOf(10L, 20L), p.releases.map { it.id }.toSet())
    }

    @Test fun `two copies of one release stay two copies`() {
        val p = Merger.plan(emptyList(), emptySet(), remote(listOf(item(1, 10), item(2, 10))))
        assertEquals(2, p.instances.size)
        assertEquals(1, p.releases.size)
    }

    @Test fun `copies gone from Discogs are removed with their orphan releases`() {
        val local = listOf(LocalInstance(1, 10, 1, 0), LocalInstance(2, 20, 1, 0))
        val p = Merger.plan(local, setOf(10, 20), remote(listOf(item(1, 10))))
        assertEquals(listOf(2L), p.deleteInstanceIds)
        assertEquals(listOf(20L), p.deleteReleaseIds)
        assertEquals(1, p.summary.removed)
    }

    @Test fun `release kept when only the wantlist still refers to it`() {
        val local = listOf(LocalInstance(2, 20, 1, 0))
        val want = WantDto(20, basic = BasicInformationDto(20, "Wanted"))
        val p = Merger.plan(local, setOf(20), remote(emptyList(), listOf(want)))
        assertEquals(listOf(2L), p.deleteInstanceIds)
        assertTrue(p.deleteReleaseIds.isEmpty())
        assertEquals(1, p.wants.size)
    }

    @Test fun `moved or re-rated copies count as changed`() {
        val local = listOf(LocalInstance(1, 10, 1, 0), LocalInstance(2, 20, 1, 3), LocalInstance(3, 30, 1, 0))
        val p = Merger.plan(local, setOf(10, 20, 30), remote(listOf(item(1, 10, folder = 5), item(2, 20, rating = 4), item(3, 30))))
        assertEquals(MergeSummary(added = 0, removed = 0, changed = 2, total = 3), p.summary)
    }

    @Test fun `notes are carried per copy`() {
        val p = Merger.plan(emptyList(), emptySet(), remote(listOf(item(1, 10, notes = listOf(NoteDto(1, "VG+"), NoteDto(2, "NM"))))))
        assertEquals(listOf("VG+", "NM"), p.notes.map { it.value })
        assertTrue(p.notes.all { it.instanceId == 1L })
    }

    @Test fun `duplicate item across pages is counted once`() {
        val p = Merger.plan(emptyList(), emptySet(), remote(listOf(item(1, 10), item(1, 10))))
        assertEquals(1, p.instances.size)
        assertEquals(1, p.summary.added)
    }
}
