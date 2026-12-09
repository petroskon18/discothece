package app.crate.scanner.data.photo

import app.crate.scanner.data.remote.DiscogsApi
import app.crate.scanner.data.remote.SearchResultDto
import app.crate.scanner.data.scan.Barcode
import app.crate.scanner.data.scan.lookUpBarcode
import app.crate.scanner.data.scan.releasesOf
import app.crate.scanner.util.L
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

sealed interface MatchResult {
    data class Matches(val matches: List<RankedMatch>) : MatchResult
    /** Nothing in the photo looked like a catalogue number, barcode or name. */
    data object NothingToSearch : MatchResult
    data object Offline : MatchResult
    data object SignedOut : MatchResult
    data class Problem(val code: Int) : MatchResult
}

/**
 * Turns the text read from a photo into a few Discogs searches (at most ~7 requests, through the
 * shared rate limiter) and ranks what comes back. Runs while the user waits; nothing is queued.
 */
@Singleton
class LabelMatcher @Inject constructor(private val api: DiscogsApi) {

    suspend fun find(lines: List<FoundLine>): MatchResult {
        val clues = LabelClues.of(lines)
        if (clues.isEmpty) return MatchResult.NothingToSearch
        return try {
            val batches = mutableListOf<Pair<Source, List<SearchResultDto>>>()
            for (b in clues.barcodes.take(2)) {
                val code = Barcode.normalize(b) ?: continue
                val hits = lookUpBarcode(code) { api.search(it) }.matches
                if (hits.isNotEmpty()) batches += Source.Barcode to hits
            }
            // A barcode printed on the sleeve settles it; the other searches would only add noise.
            if (batches.isEmpty()) {
                for (c in clues.catnos) batches += Source.Catno(c) to search("catno" to c)
                for ((i, q) in clues.queries.withIndex()) {
                    val hits = search("q" to q).filter { i == 0 || LabelMatch.credible(it, clues) }
                    if (hits.isNotEmpty()) { batches += Source.Text to hits; break }
                }
            }
            val ranked = LabelMatch.rank(LabelMatch.collect(batches), clues).take(MAX_SHOWN)
            L.d("Label match: barcodes=${clues.barcodes} catnos=${clues.catnos} queries=${clues.queries} -> ${ranked.size} (best ${ranked.firstOrNull()?.let { "${it.result.title} %.1f".format(it.score) }})")
            MatchResult.Matches(ranked)
        } catch (e: IOException) {
            L.w("Label match: offline", e); MatchResult.Offline
        } catch (e: HttpException) {
            L.w("Label match: HTTP ${e.code()}", e)
            if (e.code() == 401) MatchResult.SignedOut else MatchResult.Problem(e.code())
        }
    }

    private suspend fun search(filter: Pair<String, String>): List<SearchResultDto> =
        releasesOf(api.search(mapOf("type" to "release", "per_page" to "25", filter)))

    companion object { const val MAX_SHOWN = 8 }
}
