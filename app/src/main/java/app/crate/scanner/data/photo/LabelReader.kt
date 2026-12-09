package app.crate.scanner.data.photo

import android.graphics.Bitmap
import app.crate.scanner.BuildConfig
import app.crate.scanner.util.L
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class LabelResult(val lines: List<FoundLine>, val millis: Long)

/**
 * Reads the text on a label or sleeve photo with ML Kit's bundled Latin model: on the phone,
 * offline, nothing uploaded. Lines are grouped by the angle they run at and tidied by [LabelText].
 */
@Singleton
class LabelReader @Inject constructor() {
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    suspend fun read(photo: Bitmap): LabelResult = withContext(Dispatchers.Default) {
        val start = System.currentTimeMillis()
        val image = shrink(photo)
        // One pass: ML Kit's v2 model finds text at any angle on its own (checked on the phone with
        // labels turned 30, 45 and 90 degrees), so reading the photo turned four ways only cost 4x.
        val text = recognizer.process(InputImage.fromBitmap(image, 0)).await()
        val readings = text.textBlocks.flatMap { b -> b.lines }
            .groupBy { LabelText.turnOf(it.angle) }
            .map { (turn, ls) -> Reading(turn, ls.map { l -> TextLine(l.text, l.confidence, l.boundingBox?.top ?: 0, l.boundingBox?.left ?: 0) }) }
        val lines = LabelText.merge(readings)
        val ms = System.currentTimeMillis() - start
        L.d("Label read: ${lines.size} lines in ${ms}ms (${image.width}x${image.height}; by angle ${readings.associate { it.rotation to it.lines.size }})")
        if (BuildConfig.DEBUG) lines.forEach { L.d("  line ${it.rotation} ${"%.2f".format(it.confidence)} | ${it.text}") }
        LabelResult(lines, ms)
    }

    /** ML Kit wants characters at least ~16 px tall; beyond ~2000 px it only gets slower. */
    private fun shrink(b: Bitmap): Bitmap {
        val longest = maxOf(b.width, b.height)
        if (longest <= MAX_SIDE) return b
        val f = MAX_SIDE.toFloat() / longest
        return Bitmap.createScaledBitmap(b, (b.width * f).toInt(), (b.height * f).toInt(), true)
    }

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
        addOnSuccessListener { c.resume(it) }
        addOnFailureListener { c.resumeWithException(it) }
    }

    companion object { const val MAX_SIDE = 2048 }
}

/** Photos handed to the photo screen from outside the camera (debug builds: from adb). */
@Singleton
class PhotoInbox @Inject constructor() {
    private val _photos = MutableSharedFlow<Bitmap>(extraBufferCapacity = 1)
    val photos: SharedFlow<Bitmap> = _photos.asSharedFlow()
    fun offer(b: Bitmap) = _photos.tryEmit(b)
}
