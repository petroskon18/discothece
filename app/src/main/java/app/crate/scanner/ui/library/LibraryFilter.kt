package app.crate.scanner.ui.library

import app.crate.scanner.data.local.ReleaseEntity
import java.text.Normalizer

enum class Scope { Collection, Wantlist }

enum class SortKey(val label: String) {
    Artist("Artist"), Title("Title"), Label("Label"), Year("Year"), Added("Date added")
}

/** One thing on a shelf: an owned copy (collection) or a wanted release. */
data class ShelfEntry(
    val key: String,
    val release: ReleaseEntity,
    val argb: Int?,
    val folderId: Long?,
    val rating: Int,
    val dateAdded: Long?,
)

data class LibraryQuery(
    val text: String = "",
    val sort: SortKey = SortKey.Artist,
    val folderId: Long? = null,
    val format: String? = null,
    val decade: Int? = null,
) {
    val filterCount: Int get() = listOfNotNull(folderId, format, decade).size
}

data class ShelfGroup(val key: String, val title: String, val folderId: Long?, val entries: List<ShelfEntry>)

data class Facets(val formats: List<Pair<String, Int>>, val decades: List<Pair<Int, Int>>, val folders: List<Pair<Long, Int>>)

private val marks = Regex("\\p{Mn}+")
private val separators = Regex("[\\s\\-._/·]")

/** Lowercase, accents removed: "Φοίβος" and "φοιβος" match, "Björk" and "bjork" match. */
fun fold(s: String): String = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(marks, "")

/** Catalogue numbers compare without spaces/dashes: "INN 227L" = "inn-227l" = "INN227L". */
fun compact(s: String): String = fold(s).replace(separators, "")

fun formatBucket(r: ReleaseEntity): String {
    val name = r.formats.firstOrNull()?.name.orEmpty()
    val n = name.lowercase()
    return when {
        n.contains("vinyl") || n.contains("lathe") || n.contains("acetate") -> "Vinyl"
        n == "cd" || n == "cdr" || n.contains("sacd") -> "CD"
        n.contains("cassette") -> "Cassette"
        name.isBlank() -> "Other"
        else -> name
    }
}

fun decadeOf(year: Int): Int? = if (year > 0) year / 10 * 10 else null

fun matches(e: ShelfEntry, text: String): Boolean {
    val tokens = fold(text).split(' ').filter { it.isNotBlank() }
    if (tokens.isEmpty()) return true
    val r = e.release
    val hay = fold(buildString {
        append(r.artist); append(' '); append(r.title)
        r.labels.forEach { append(' '); append(it.name) }
    })
    val catnos = r.labels.map { compact(it.catno) }
    return tokens.all { t -> hay.contains(t) || catnos.any { it.contains(compact(t)) } }
}

/** Compares strings with embedded numbers naturally: "INN 9" < "INN 10". */
fun naturalCompare(a: String, b: String): Int {
    val ra = Regex("\\d+|\\D+").findAll(a).map { it.value }.toList()
    val rb = Regex("\\d+|\\D+").findAll(b).map { it.value }.toList()
    for (i in 0 until minOf(ra.size, rb.size)) {
        val x = ra[i]; val y = rb[i]
        val c = if (x[0].isDigit() && y[0].isDigit()) {
            x.trimStart('0').length.compareTo(y.trimStart('0').length).takeIf { it != 0 } ?: x.trimStart('0').compareTo(y.trimStart('0'))
        } else x.compareTo(y)
        if (c != 0) return c
    }
    return ra.size.compareTo(rb.size)
}

private val byArtist = compareBy<ShelfEntry>({ it.release.artistSort }, { it.release.year }, { fold(it.release.title) })

fun comparatorFor(sort: SortKey): Comparator<ShelfEntry> = when (sort) {
    SortKey.Artist -> byArtist
    SortKey.Title -> compareBy<ShelfEntry> { fold(it.release.title) }.then(byArtist)
    SortKey.Label -> Comparator<ShelfEntry> { a, b ->
        val la = fold(a.release.labels.firstOrNull()?.name.orEmpty())
        val lb = fold(b.release.labels.firstOrNull()?.name.orEmpty())
        la.compareTo(lb).takeIf { it != 0 }
            ?: naturalCompare(compact(a.release.labels.firstOrNull()?.catno.orEmpty()), compact(b.release.labels.firstOrNull()?.catno.orEmpty()))
    }.then(byArtist)
    // Unknown year (0) goes last.
    SortKey.Year -> compareBy<ShelfEntry> { if (it.release.year > 0) it.release.year else Int.MAX_VALUE }.then(byArtist)
    // Newest first; unknown dates last.
    SortKey.Added -> compareByDescending<ShelfEntry> { it.dateAdded ?: Long.MIN_VALUE }.then(byArtist)
}

fun applyQuery(entries: List<ShelfEntry>, q: LibraryQuery): List<ShelfEntry> = entries
    .asSequence()
    .filter { q.folderId == null || it.folderId == q.folderId }
    .filter { q.format == null || formatBucket(it.release) == q.format }
    .filter { q.decade == null || decadeOf(it.release.year) == q.decade }
    .filter { matches(it, q.text) }
    .sortedWith(comparatorFor(q.sort))
    .toList()

fun facets(entries: List<ShelfEntry>): Facets = Facets(
    formats = entries.groupingBy { formatBucket(it.release) }.eachCount().toList().sortedByDescending { it.second },
    decades = entries.mapNotNull { decadeOf(it.release.year) }.groupingBy { it }.eachCount().toList().sortedBy { it.first },
    folders = entries.mapNotNull { it.folderId }.groupingBy { it }.eachCount().toList(),
)

/**
 * Collection: one shelf per folder (named folders A–Z, then Uncategorized), each in sort order.
 * Wantlist: a single shelf.
 */
fun shelves(entries: List<ShelfEntry>, scope: Scope, folderNames: Map<Long, String>): List<ShelfGroup> {
    if (entries.isEmpty()) return emptyList()
    if (scope == Scope.Wantlist) return listOf(ShelfGroup("want", "Wantlist", null, entries))
    return entries.groupBy { it.folderId }
        .map { (id, list) -> ShelfGroup("f$id", folderNames[id] ?: "Folder", id, list) }
        .sortedWith(compareBy<ShelfGroup>({ it.folderId == 1L }, { fold(it.title) }))
}
