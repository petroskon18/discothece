package app.crate.scanner.ui.scan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crate.scanner.data.local.ScanEntity
import app.crate.scanner.data.scan.ScanQueue
import app.crate.scanner.data.scan.ScanResult
import app.crate.scanner.data.scan.ScanSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CrateUi(val loaded: Boolean = false, val scans: List<ScanEntity> = emptyList()) {
    val copies: Int get() = scans.sumOf { it.copies }
}

@HiltViewModel
class CrateViewModel @Inject constructor(private val queue: ScanQueue) : ViewModel() {
    val ui: StateFlow<CrateUi> = queue.scans.map { CrateUi(true, it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CrateUi())

    private val _typedMessage = MutableStateFlow<String?>(null)
    val typedMessage = _typedMessage.asStateFlow()

    fun addCopy(id: Long) { viewModelScope.launch { queue.addCopy(id) } }
    fun removeCopy(id: Long) { viewModelScope.launch { queue.removeCopy(id) } }
    fun remove(id: Long) { viewModelScope.launch { queue.remove(id) } }
    fun clear() { viewModelScope.launch { queue.clear() } }

    /** For a barcode that won't scan: type the digits printed under it. */
    fun type(text: String, onSaved: () -> Unit) {
        viewModelScope.launch {
            _typedMessage.value = when (val r = queue.record(text, source = ScanSource.Typed)) {
                is ScanResult.Added -> { onSaved(); null }
                is ScanResult.AlreadyInCrate -> "Already in the crate"
                is ScanResult.NotABarcode -> "A barcode has 8, 12 or 13 digits"
                ScanResult.Repeat -> null
            }
        }
    }
}
