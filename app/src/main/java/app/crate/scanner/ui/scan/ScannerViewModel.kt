package app.crate.scanner.ui.scan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crate.scanner.data.local.ScanEntity
import app.crate.scanner.data.scan.ScanQueue
import app.crate.scanner.data.scan.ScanResult
import app.crate.scanner.data.scan.ScanSource
import app.crate.scanner.data.scan.Symbology
import app.crate.scanner.data.settings.ScanPrefs
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The line under the counter: what the last scan did. */
sealed interface LastScan {
    data class Added(val scan: ScanEntity) : LastScan
    data class AlreadyInCrate(val scan: ScanEntity, val copies: Int) : LastScan
}

data class ScannerUi(val count: Int = 0, val last: LastScan? = null, val sound: Boolean = true)

@HiltViewModel
class ScannerViewModel @Inject constructor(
    private val queue: ScanQueue,
    private val prefs: ScanPrefs,
) : ViewModel() {

    /** Feedback events (haptic + sound) for the screen; repeats are already filtered out. */
    val events: SharedFlow<ScanResult> = queue.events

    private val lastEvent = queue.events
        .filter { it is ScanResult.Added || it is ScanResult.AlreadyInCrate }
        .onStart<ScanResult?> { emit(null) }

    val ui: StateFlow<ScannerUi> = combine(queue.scans, lastEvent, prefs.sound) { scans, ev, sound ->
        val last = when (ev) {
            is ScanResult.Added -> LastScan.Added(ev.scan)
            // Show the live copy count, so "+1 copy" updates in place.
            is ScanResult.AlreadyInCrate -> LastScan.AlreadyInCrate(ev.scan, scans.firstOrNull { it.id == ev.scan.id }?.copies ?: ev.scan.copies)
            else -> null
        }
        ScannerUi(scans.size, last, sound)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ScannerUi())

    fun onDetected(raw: String, symbology: Symbology) {
        viewModelScope.launch { queue.record(raw, symbology, ScanSource.Camera) }
    }

    fun addCopy(id: Long) { viewModelScope.launch { queue.addCopy(id) } }

    fun setSound(on: Boolean) { viewModelScope.launch { prefs.setSound(on) } }
}
