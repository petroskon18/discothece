package app.crate.scanner.data.release

import android.content.Context
import androidx.palette.graphics.Palette
import app.crate.scanner.data.local.CoverColorEntity
import app.crate.scanner.data.local.LibraryDao
import app.crate.scanner.util.L
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Samples one calm colour per cover for its spine. Prefers the dominant colour; if the cover is
 * mostly white or black (very common), falls back to a muted swatch so spines aren't all grey.
 */
@Singleton
class CoverColors @Inject constructor(
    @ApplicationContext private val context: Context,
    private val imageLoader: ImageLoader,
    private val dao: LibraryDao,
) {
    private val inFlight = mutableSetOf<Long>()
    private val lock = Mutex()

    suspend fun ensure(releaseId: Long, coverUrl: String) {
        if (coverUrl.isBlank()) return
        lock.withLock { if (!inFlight.add(releaseId)) return }
        try {
            val req = ImageRequest.Builder(context).data(coverUrl).size(96).allowHardware(false).build()
            val result = imageLoader.execute(req) as? SuccessResult ?: return
            val argb = withContext(Dispatchers.Default) { pick(Palette.from(result.image.toBitmap()).generate()) }
            dao.insertCoverColor(CoverColorEntity(releaseId, coverUrl, argb))
        } catch (e: Exception) {
            L.w("Cover colour failed for $releaseId", e)
        } finally {
            lock.withLock { inFlight.remove(releaseId) }
        }
    }

    private fun pick(p: Palette): Int {
        val dominant = p.dominantSwatch
        fun isNeutral(rgb: Int): Boolean {
            val hsl = FloatArray(3).also { androidx.core.graphics.ColorUtils.colorToHSL(rgb, it) }
            return hsl[1] < 0.12f || hsl[2] > 0.92f || hsl[2] < 0.07f
        }
        if (dominant != null && !isNeutral(dominant.rgb)) return dominant.rgb
        return (p.mutedSwatch ?: p.darkMutedSwatch ?: p.vibrantSwatch ?: dominant)?.rgb ?: 0xFF3B3632.toInt()
    }
}
