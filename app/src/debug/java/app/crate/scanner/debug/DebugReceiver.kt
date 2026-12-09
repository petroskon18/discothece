package app.crate.scanner.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.crate.scanner.data.local.InstanceEntity
import app.crate.scanner.data.local.LibraryDao
import app.crate.scanner.data.local.NoteEntity
import app.crate.scanner.data.outbox.OutboxScheduler
import app.crate.scanner.data.photo.PhotoInbox
import app.crate.scanner.data.remote.SimulatedOffline
import app.crate.scanner.data.scan.ScanQueue
import app.crate.scanner.data.scan.ScanSource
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
 *   adb shell am broadcast -a app.crate.scanner.debug.DEBUG_SCAN -p app.crate.scanner.debug --es barcodes "5099902987729,0077774600125"
 *   adb shell am broadcast -a app.crate.scanner.debug.CLEAR_CRATE -p app.crate.scanner.debug
 *   adb shell am broadcast -a app.crate.scanner.debug.OFFLINE -p app.crate.scanner.debug --ez on true
 *   adb push label.jpg /sdcard/Android/data/app.crate.scanner.debug/files/debug/
 *   adb shell am broadcast -a app.crate.scanner.debug.DEBUG_PHOTO -p app.crate.scanner.debug --es file label.jpg
 *
 * DEBUG_PHOTO hands an image from the app's own files to the open photo screen, as if the
 * camera had taken it (the screen must be open: Scanner → "No barcode? Photograph the label").
 *
 * OFFLINE makes every Discogs call fail like a lost connection (without touching the phone's
 * network settings), to check that edits wait in the outbox and go out once it's switched off.
 *
 * DEBUG_SCAN feeds codes through the same path as the camera (normaliser, repeat filter, crate),
 * one after another, so a code listed twice is dropped as a repeat just like a held sleeve.
 *
 * SEED_LOCAL puts local-only "copies" of the wantlist releases into the phone's library so the
 * shelf, folders and copies UI can be checked with an empty Discogs collection. Nothing is sent
 * to Discogs; ids are negative, and the next full pull removes them.
 */
@AndroidEntryPoint
class DebugReceiver : BroadcastReceiver() {
    @Inject lateinit var dao: LibraryDao
    @Inject lateinit var scanQueue: ScanQueue
    @Inject lateinit var outboxScheduler: OutboxScheduler
    @Inject lateinit var photoInbox: PhotoInbox

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    "app.crate.scanner.debug.SEED_LOCAL" -> seed()
                    "app.crate.scanner.debug.CLEAR_LOCAL" -> clear()
                    "app.crate.scanner.debug.DEBUG_SCAN" -> scan(intent.getStringExtra("barcodes").orEmpty())
                    "app.crate.scanner.debug.DEBUG_PHOTO" -> photo(context, intent.getStringExtra("file").orEmpty())
                    "app.crate.scanner.debug.CLEAR_CRATE" -> { scanQueue.clear(); L.d("CLEAR_CRATE: crate emptied") }
                    "app.crate.scanner.debug.OFFLINE" -> {
                        SimulatedOffline.on = intent.getBooleanExtra("on", true)
                        L.d("OFFLINE: simulated offline ${if (SimulatedOffline.on) "on" else "off"}")
                        if (!SimulatedOffline.on) outboxScheduler.kick()
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    private fun photo(context: Context, name: String) {
        val dir = context.getExternalFilesDir("debug") ?: return
        val f = java.io.File(dir, java.io.File(name).name) // no paths outside the app's own folder
        val bmp = android.graphics.BitmapFactory.decodeFile(f.path)
        if (bmp == null) { L.w("DEBUG_PHOTO: can't read ${f.name}"); return }
        L.d("DEBUG_PHOTO: ${f.name} ${bmp.width}x${bmp.height} -> ${if (photoInbox.offer(bmp)) "photo screen" else "dropped"}")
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

    private suspend fun scan(list: String) {
        val codes = list.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }
        val results = codes.map { scanQueue.record(it, source = ScanSource.Debug)::class.simpleName }
        L.d("DEBUG_SCAN: ${codes.size} codes -> ${results.groupingBy { it }.eachCount()}")
    }

    private suspend fun clear() {
        dao.deleteSeededNotes()
        dao.deleteSeededInstances()
        L.d("CLEAR_LOCAL: local test copies removed")
    }
}
