package app.crate.scanner.ui.photo

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crate.scanner.data.photo.FoundLine
import app.crate.scanner.data.photo.LabelReader
import app.crate.scanner.data.photo.PhotoInbox
import app.crate.scanner.util.L
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface PhotoState {
    data object Aiming : PhotoState
    data class Reading(val photo: Bitmap) : PhotoState
    data class Read(val photo: Bitmap, val lines: List<FoundLine>, val millis: Long) : PhotoState
    data class Failed(val photo: Bitmap) : PhotoState
}

/** Holds the one photo being read. Nothing is saved: leaving the screen drops it. */
@HiltViewModel
class PhotoViewModel @Inject constructor(
    private val reader: LabelReader,
    inbox: PhotoInbox,
) : ViewModel() {
    private val _state = MutableStateFlow<PhotoState>(PhotoState.Aiming)
    val state: StateFlow<PhotoState> = _state.asStateFlow()
    private var job: Job? = null

    init {
        viewModelScope.launch { inbox.photos.collect(::read) }
    }

    fun read(photo: Bitmap) {
        job?.cancel()
        _state.value = PhotoState.Reading(photo)
        job = viewModelScope.launch {
            _state.value = runCatching { reader.read(photo) }.fold(
                onSuccess = { PhotoState.Read(photo, it.lines, it.millis) },
                onFailure = { L.w("Label read failed", it); PhotoState.Failed(photo) },
            )
        }
    }

    fun retake() {
        job?.cancel()
        _state.value = PhotoState.Aiming
    }
}
