package app.crate.scanner.ui.photo

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crate.scanner.data.photo.FoundLine
import app.crate.scanner.data.photo.LabelClues
import app.crate.scanner.data.photo.LabelMatcher
import app.crate.scanner.data.photo.LabelReader
import app.crate.scanner.data.photo.MatchResult
import app.crate.scanner.data.photo.PhotoInbox
import app.crate.scanner.data.scan.ScanQueue
import app.crate.scanner.data.scan.splitSearchTitle
import app.crate.scanner.util.L
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface PhotoState {
    data object Aiming : PhotoState
    data class Reading(val photo: Bitmap) : PhotoState
    /** [matches] is null while Discogs is being searched. */
    data class Read(
        val photo: Bitmap, val lines: List<FoundLine>, val millis: Long, val matches: MatchResult? = null,
        /** The match the user tapped; adding it to the crate is their confirmation. */
        val chosen: Long? = null,
    ) : PhotoState
    data class Failed(val photo: Bitmap) : PhotoState
}

/** Holds the one photo being read. Nothing is saved: leaving the screen drops it. */
@HiltViewModel
class PhotoViewModel @Inject constructor(
    private val reader: LabelReader,
    private val matcher: LabelMatcher,
    private val queue: ScanQueue,
    inbox: PhotoInbox,
) : ViewModel() {
    private val _state = MutableStateFlow<PhotoState>(PhotoState.Aiming)
    val state: StateFlow<PhotoState> = _state.asStateFlow()
    private var job: Job? = null
    private val _added = MutableSharedFlow<String>(extraBufferCapacity = 1)
    /** What was just put in the crate, for a short note on the camera view. */
    val added: SharedFlow<String> = _added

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

    fun choose(releaseId: Long) {
        val s = _state.value as? PhotoState.Read ?: return
        _state.value = s.copy(chosen = releaseId.takeUnless { it == s.chosen })
    }

    /** Puts the photo in the crate (chosen match = Ready, else to choose or search later) and aims again. */
    fun addToCrate() {
        val s = _state.value as? PhotoState.Read ?: return
        if (s.matches == null) return
        val ranked = (s.matches as? MatchResult.Matches)?.matches.orEmpty()
        val summary = LabelClues.of(s.lines).summary(s.lines)
        _state.value = PhotoState.Aiming
        viewModelScope.launch {
            queue.recordPhoto(summary, ranked.map { it.result }, s.chosen)
            val title = ranked.firstOrNull { it.result.id == s.chosen }?.result?.title?.let { splitSearchTitle(it).second }
            _added.tryEmit(if (title != null) "$title is in the crate" else "In the crate to choose later")
        }
    }

    fun retake() {
        job?.cancel()
        _state.value = PhotoState.Aiming
    }
}
