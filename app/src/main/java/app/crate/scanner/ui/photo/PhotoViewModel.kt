package app.crate.scanner.ui.photo

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crate.scanner.data.photo.FoundLine
import app.crate.scanner.data.photo.LabelMatcher
import app.crate.scanner.data.photo.LabelReader
import app.crate.scanner.data.photo.MatchResult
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
    /** [matches] is null while Discogs is being searched. */
    data class Read(val photo: Bitmap, val lines: List<FoundLine>, val millis: Long, val matches: MatchResult? = null) : PhotoState
    data class Failed(val photo: Bitmap) : PhotoState
}

/** Holds the one photo being read. Nothing is saved: leaving the screen drops it. */
@HiltViewModel
class PhotoViewModel @Inject constructor(
    private val reader: LabelReader,
    private val matcher: LabelMatcher,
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
            val read = runCatching { reader.read(photo) }.getOrElse {
                L.w("Label read failed", it)
                _state.value = PhotoState.Failed(photo)
                return@launch
            }
            val shown = PhotoState.Read(photo, read.lines, read.millis)
            _state.value = shown
            _state.value = shown.copy(matches = matcher.find(read.lines))
        }
    }

    fun retake() {
        job?.cancel()
        _state.value = PhotoState.Aiming
    }
}
