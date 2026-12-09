package app.crate.scanner.data.photo

import app.crate.scanner.data.remote.SearchResultDto
import app.crate.scanner.data.scan.splitSearchTitle
import app.crate.scanner.data.sync.stripDisambiguation

/** How a search result was found from the photo. */
sealed interface Source {
    /** The release lists a barcode printed in the photo. */
    data object Barcode : Source
    data class Catno(val catno: String) : Source
    data object Text : Source
}

/** One search result with everything that found it; [position] is its best place in Discogs' own order. */
data class Found(val result: SearchResultDto, val sources: Set<Source>, val position: Int)

data class RankedMatch(val result: SearchResultDto, val score: Double, val reasons: List<String>)

object LabelMatch {
    /** Joins results found by several searches into one entry per release. */
    fun collect(batches: List<Pair<Source, List<SearchResultDto>>>): List<Found> {
        val byId = LinkedHashMap<Long, Found>()
        for ((source, results) in batches) results.forEachIndexed { i, r ->
            val old = byId[r.id]
            byId[r.id] = if (old == null) Found(r, setOf(source), i) else old.copy(sources = old.sources + source, position = minOf(old.position, i))
        }
        return byId.values.toList()
    }

    /**
     * Best first. A barcode printed on the sleeve is near-proof; a catalogue number Discogs lists for the
     * release is strong; words of the artist and title seen in the photo separate the right record from
     * other releases that merely share a number. Being found by several searches, and Discogs' own order,
     * only break ties.
     */
    fun rank(found: List<Found>, clues: Clues): List<RankedMatch> = found.map { f ->
        val r = f.result
        val reasons = mutableListOf<String>()
        var score = 0.0
        if (Source.Barcode in f.sources) { score += 10; reasons += "Barcode matches" }
        val (artist, title) = splitSearchTitle(r.title)
        val artistSeen = seen(artist, clues.words)
        val titleSeen = seen(title, clues.words)
        val catno = clues.catnos.firstOrNull { catnoMatches(r.catno.orEmpty(), it) }
        // Numbers are shared across labels and decades: a matching number counts double only for the right names.
        if (catno != null) { score += 3 + 3 * maxOf(artistSeen, titleSeen); reasons += "Cat. no. ${r.catno} matches" }
        score += 2.5 * artistSeen + 2.5 * titleSeen
        when {
            artistSeen >= 0.99 && titleSeen >= 0.99 -> reasons += "Artist and title in the photo"
            titleSeen >= 0.99 -> reasons += "Title in the photo"
            artistSeen >= 0.99 -> reasons += "Artist in the photo"
        }
        val label = r.label.firstOrNull()?.let(::stripDisambiguation).orEmpty()
        if (label.isNotBlank() && seen(label, clues.words) >= 0.99) { score += 1; reasons += "Label in the photo" }
        if (reasons.isEmpty() && Source.Text in f.sources) reasons += "Found from the printed text"
        score += 0.5 * (f.sources.size - 1) + 1.0 / (2 + f.position)
        RankedMatch(r, score, reasons)
    }.sortedByDescending { it.score }

    /**
     * Whether a result from a fallback search (fewer, shorter words) deserves a place: its artist or title
     * must show in the photo, or its catalogue number. A pair of words alone finds too much ("SET FIRE"
     * finds songs by other people). Results of the fullest search are trusted as they are.
     */
    fun credible(r: SearchResultDto, clues: Clues): Boolean {
        val (artist, title) = splitSearchTitle(r.title)
        return clues.catnos.any { catnoMatches(r.catno.orEmpty(), it) } || seen(artist, clues.words) + seen(title, clues.words) >= 1.0
    }

    /** Catalogue numbers are compared without spaces, dashes or case; a read fragment of 5+ characters counts. */
    fun catnoMatches(listed: String, read: String): Boolean {
        val a = LabelText.key(listed)
        val b = LabelText.key(read)
        if (a.isEmpty() || b.isEmpty()) return false
        return a == b || (b.length >= 5 && a.contains(b))
    }

    /** Share of a name's words (2+ characters, not "the"/"of"…) found among the words read; near-misses count. */
    fun seen(name: String, words: Set<String>): Double {
        val parts = name.lowercase().split(Regex("""[^\p{L}\p{N}]+""")).filter { it.length >= 2 && it !in skip }
        if (parts.isEmpty()) return 0.0
        return parts.count { p -> p in words || (p.length >= 4 && words.any { closeEnough(p, it) }) }.toDouble() / parts.size
    }

    private val skip = setOf("the", "of", "and", "an", "to", "in", "on")

    /** One letter added, dropped or misread (OCR's usual slips). */
    private fun closeEnough(a: String, b: String): Boolean {
        if (kotlin.math.abs(a.length - b.length) > 1) return false
        var i = 0; var j = 0; var edits = 0
        while (i < a.length && j < b.length) {
            if (a[i] == b[j]) { i++; j++; continue }
            if (++edits > 1) return false
            when {
                a.length > b.length -> i++
                a.length < b.length -> j++
                else -> { i++; j++ }
            }
        }
        return edits + (a.length - i) + (b.length - j) <= 1
    }
}
