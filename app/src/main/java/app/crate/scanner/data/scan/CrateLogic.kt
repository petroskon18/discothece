package app.crate.scanner.data.scan

import app.crate.scanner.data.local.ScanMatchEntity
import app.crate.scanner.data.local.ScanState
import app.crate.scanner.data.remote.SearchPage
import app.crate.scanner.data.remote.SearchResultDto
import app.crate.scanner.data.sync.stripDisambiguation
import kotlinx.serialization.json.JsonPrimitive

/** Until the user says otherwise (brief 0.5), every add goes into this folder. */
const val SCANNER_TEST_FOLDER = "Scanner Test"

/** "Artist - Title" → artist, title. Discogs marks name variations with "*"; drop it and "(2)" suffixes. */
fun splitSearchTitle(full: String): Pair<String, String> {
    val i = full.indexOf(" - ")
    if (i < 0) return "" to full.trim()
    val artist = full.substring(0, i)
        .replace("*", "")
        .replace(Regex("""\s\(\d+\)(?=\s|,|$)"""), "")
        .trim()
    return artist to full.substring(i + 3).trim()
}

fun SearchResultDto.yearInt(): Int = (year as? JsonPrimitive)?.content?.toIntOrNull() ?: 0

fun SearchResultDto.toMatch(scanId: Long, position: Int): ScanMatchEntity {
    val (artist, title) = splitSearchTitle(this.title)
    return ScanMatchEntity(
        scanId = scanId,
        releaseId = id,
        position = position,
        title = title,
        artist = artist,
        label = label.firstOrNull()?.let(::stripDisambiguation).orEmpty(),
        catno = catno.orEmpty().takeUnless { it.equals("none", ignoreCase = true) }.orEmpty(),
        country = country.orEmpty(),
        year = yearInt(),
        format = format.distinct().joinToString(", "),
        thumb = thumb,
        coverImage = coverImage,
    )
}

/** Releases only, each once, in Discogs' order. */
fun releasesOf(page: SearchPage): List<SearchResultDto> =
    page.results.filter { it.type == "release" }.distinctBy { it.id }

data class LookupOutcome(
    val state: ScanState,
    val releaseId: Long?,
    val matches: List<SearchResultDto>,
    val variant: String?,
    /** How many results Discogs returned before keeping only exact barcode matches. */
    val loose: Int = 0,
)

/**
 * Discogs' `barcode=` search is a loose text match (a pen's EAN can "find" a record), so keep only
 * releases that list this exact barcode. Listed barcodes are free text ("7 24385 52292 5"), so
 * they are compared in canonical form: a UPC-A and its EAN-13 count as equal.
 */
fun listsBarcode(r: SearchResultDto, b: NormalizedBarcode): Boolean =
    r.barcode.any { listed -> Barcode.normalize(listed)?.code == b.code || Barcode.digits(listed) == b.raw }

/**
 * Tries each barcode form in turn (as read, canonical GTIN-13, without the UPC leading zero) and
 * stops at the first that Discogs knows. One hit → Ready, several → Choose, none → NoMatch.
 */
suspend fun lookUpBarcode(b: NormalizedBarcode, search: suspend (Map<String, String>) -> SearchPage): LookupOutcome {
    var loose = 0
    for (v in Barcode.searchVariants(b)) {
        val all = releasesOf(search(mapOf("barcode" to v, "type" to "release", "per_page" to "100")))
        loose = maxOf(loose, all.size)
        val hits = all.filter { listsBarcode(it, b) }
        if (hits.isNotEmpty()) {
            return LookupOutcome(if (hits.size == 1) ScanState.Ready else ScanState.Choose, hits.singleOrNull()?.id, hits, v, all.size)
        }
    }
    return LookupOutcome(ScanState.NoMatch, null, emptyList(), null, loose)
}

/** Query for "Search Discogs" on a scan with no match. Blank fields are left out. */
fun manualQuery(artist: String, title: String, catno: String): Map<String, String> = buildMap {
    put("type", "release")
    put("per_page", "50")
    artist.trim().takeIf { it.isNotEmpty() }?.let { put("artist", it) }
    title.trim().takeIf { it.isNotEmpty() }?.let { put("release_title", it) }
    catno.trim().takeIf { it.isNotEmpty() }?.let { put("catno", it) }
}

/**
 * Adds [copies] copies without ever adding one twice. [baseline] holds the instance ids that
 * existed before this scan's first attempt; anything beyond them was added by an earlier try
 * (e.g. the app died after Discogs said yes but before we wrote it down).
 */
suspend fun addCopies(
    copies: Int,
    baseline: Set<Long>,
    currentInstanceIds: List<Long>,
    post: suspend () -> Unit,
    onProgress: suspend (added: Int) -> Unit,
): Int {
    var added = currentInstanceIds.count { it !in baseline }
    onProgress(added)
    while (added < copies) {
        post()
        added++
        onProgress(added)
    }
    return added
}

fun parseBaseline(s: String?): Set<Long>? = s?.split(',')?.mapNotNull { it.trim().toLongOrNull() }?.toSet()

/** Where a photo item starts in the crate: only the user's own choice makes it Ready. */
fun photoState(candidates: Int, chosen: Long?): ScanState = when {
    chosen != null -> ScanState.Ready
    candidates > 0 -> ScanState.Choose
    else -> ScanState.NoMatch
}
