package app.crate.scanner.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.crate.scanner.data.local.InstanceEntity
import app.crate.scanner.data.local.LibraryDao
import app.crate.scanner.data.local.NoteEntity
import app.crate.scanner.util.L
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Debug-only fixtures, driven by adb:
 *   adb shell am broadcast -a app.crate.scanner.debug.SEED_LOCAL -p app.crate.scanner.debug
 *   adb shell am broadcast -a app.crate.scanner.debug.CLEAR_LOCAL -p app.crate.scanner.debug
 *
 * SEED_LOCAL puts local-only "copies" of the wantlist releases into the phone's library so the
 * shelf, folders and copies UI can be checked with an empty Discogs collection. Nothing is sent
 * to Discogs; ids are negative, and the next full pull removes them.
 */
@AndroidEntryPoint
class DebugReceiver : BroadcastReceiver() {
    @Inject lateinit var dao: LibraryDao

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    "app.crate.scanner.debug.SEED_LOCAL" -> seed()
                    "app.crate.scanner.debug.CLEAR_LOCAL" -> clear()
                }
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun seed() {
        clear()
        val releases = dao.wantReleaseIds()
        val folders = dao.realFolders().sortedBy { it.id }
        if (releases.isEmpty() || folders.isEmpty()) { L.w("SEED_LOCAL: no wants or folders"); return }
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        val copies = releases.mapIndexed { i, rel ->
            InstanceEntity(-(i + 1L), rel, folders[i % folders.size].id, rating = i % 6, dateAdded = now - i * 37 * day)
        } + InstanceEntity(-100L, releases.first(), folders.last().id, rating = 0, dateAdded = now - 3 * day) // a second copy
        dao.insertInstances(copies)
        val fields = dao.fields()
        val media = fields.firstOrNull { it.type == "dropdown" }
        val text = fields.firstOrNull { it.type == "textarea" }
        dao.insertNotes(
            listOfNotNull(
                media?.let { NoteEntity(-1L, it.id, it.options.getOrElse(1) { "Near Mint (NM or M-)" }) },
                text?.let { NoteEntity(-1L, it.id, "Test copy, local only") },
                media?.let { NoteEntity(-100L, it.id, it.options.getOrElse(3) { "Very Good Plus (VG+)" }) },
            ),
        )
        L.d("SEED_LOCAL: ${copies.size} local test copies across ${folders.size} folders")
    }

    private suspend fun clear() {
        dao.deleteSeededNotes()
        dao.deleteSeededInstances()
        L.d("CLEAR_LOCAL: local test copies removed")
    }
}
