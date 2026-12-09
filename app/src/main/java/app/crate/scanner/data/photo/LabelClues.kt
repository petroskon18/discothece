package app.crate.scanner.data.photo

import app.crate.scanner.data.scan.Barcode

/**
 * What a photo's text offers for a Discogs search.
 * - [barcodes]: 12/13-digit runs with a valid check digit (sleeve backs often print them in text).
 * - [catnos]: catalogue-number-like runs ("XLLP 520", "7460012"); Discogs' catno search ignores spaces and dashes.
 * - [queries]: free-text attempts, best first. Discogs' `q` needs every word to match, so one misread
 *   word empties it: later attempts use fewer, surer words.
 * - [words]: every word read, for ranking what comes back.
 */
data class Clues(
    val barcodes: List<String>,
    val catnos: List<String>,
    val queries: List<String>,
    val words: Set<String>,
) {
    val isEmpty get() = barcodes.isEmpty() && catnos.isEmpty() && queries.isEmpty()

    /** A few words that identify the photo in the crate: its catalogue number if it has one. */
    fun summary(lines: List<FoundLine>): String =
        (catnos.firstOrNull() ?: barcodes.firstOrNull() ?: queries.getOrNull(1) ?: queries.firstOrNull() ?: lines.firstOrNull()?.text ?: "Label photo")
            .let { if (it.length > 40) it.take(39).trimEnd() + "…" else it }
}

object LabelClues {
    /** Lines under this confidence are too unsure to search with (they still count for ranking). */
    const val QUERY_MIN_CONFIDENCE = 0.6f
    private const val FIRST_QUERY_MIN_CONFIDENCE = 0.7f
    private const val FIRST_QUERY_WORDS = 6

    /** Words that mark legal small print, playing instructions and pressing details, not the record. */
    private val boilerplate = setOf(
        "rights", "reserved", "copyright", "unauthorised", "unauthorized", "copying", "broadcasting", "prohibited",
        "manufactured", "distributed", "marketed", "licence", "license", "licensed", "printed", "made",
        "stereo", "mono", "rpm", "playing", "digital", "mastering", "remastered", "remaster",
        "www", "com", "ltd", "inc", "gmbh", "recording", "producer", "owner", "public", "performance",
    )
    private val stopwords = setOf("the", "a", "an", "of", "and", "to", "in", "on", "it", "is", "at", "by", "for", "or")
    private val notCatnoPrefix = setOf("NO", "SIDE", "RPM", "CD", "LP", "EP", "VOL", "DISC", "TRACK", "PART", "TOTAL", "TIME", "MADE", "STEREO", "MONO")

    private val digitRun = Regex("""\d+(?:[ \-.]\d+)*""")
    private val prefixedCatno = Regex("""\b([A-Z]{2,6})[ \-]?(\d{2,7})([A-Z]{0,3})\b""")
    private val time = Regex("""\d{1,2}[:.]\d{2}""")
    /** "Side A", "SIDE 2", "Side One": which side, not what is on it. */
    private val sideMark = Regex("""(?i)\s*side\s*([a-z0-9]{1,2}|one|two)?\s*""")
    private val wordSplit = Regex("""[^\p{L}\p{N}']+""")

    fun of(lines: List<FoundLine>): Clues {
        val barcodes = mutableListOf<String>()
        val prefixed = mutableListOf<String>()
        val numeric = mutableListOf<String>()
        for (l in lines) {
            val text = l.text.replace(time, " ")
            for (m in digitRun.findAll(text)) {
                val d = Barcode.digits(m.value)
                when {
                    (d.length == 12 || d.length == 13) && Barcode.checkOk(d) -> barcodes += d
                    d.length in 5..14 && l.confidence >= QUERY_MIN_CONFIDENCE -> numeric += m.value.trim()
                }
            }
            if (l.confidence < QUERY_MIN_CONFIDENCE) continue
            for (m in prefixedCatno.findAll(text)) {
                if (m.groupValues[1] in notCatnoPrefix) continue
                prefixed += m.value.trim()
            }
        }
        val catnos = (prefixed + numeric)
            .distinctBy(LabelText::key)
            .filterNot { c -> barcodes.any { it.contains(Barcode.digits(c)) && Barcode.digits(c).length == LabelText.key(c).length } }
            .take(3)

        val catnoKeys = catnos.map(LabelText::key).toSet()
        val wordLines = lines
            .filter { it.confidence >= QUERY_MIN_CONFIDENCE && LabelText.key(it.text) !in catnoKeys }
            .map { it to searchWords(it.text) }
            .filter { (_, w) -> w.isNotEmpty() }
            .sortedByDescending { (l, _) -> l.confidence }
        // One misread word empties a search, so the fallbacks try pairs of the surest lines, then the surest alone.
        val top = wordLines.take(3).map { it.second }
        val queries = buildList {
            add(takeWords(wordLines.filter { (l, _) -> l.confidence >= FIRST_QUERY_MIN_CONFIDENCE }.map { it.second }, FIRST_QUERY_WORDS))
            for ((a, b) in listOf(0 to 1, 0 to 2, 1 to 2)) if (b < top.size) add(takeWords(listOf(top[a], top[b]), 4))
            top.firstOrNull()?.let { add(takeWords(listOf(it), 4)) }
        }.filter(::specificEnough).distinct()

        val words = lines.flatMap { l -> l.text.lowercase().split(wordSplit) }
            .map { it.trim('\'') }
            .filter { it.length >= 2 && it !in stopwords }
            .toSet()
        return Clues(barcodes.distinct(), catnos, queries, words)
    }

    /** Words worth searching with from one line: no small print, no times, no track markers or stray digits. */
    fun searchWords(line: String): List<String> {
        val words = line.replace(time, " ").split(wordSplit)
            .map { it.trimStart { c -> c.isDigit() }.trim('\'') }
            .filter { w -> w.length >= 2 && w.all { it.isLetter() || it == '\'' } }
        if (words.any { it.lowercase() in boilerplate } || sideMark.matches(line)) return emptyList()
        return words.filter { it.lowercase() !in stopwords }
    }

    /** A lone short word ("MAA") finds whatever shares it; two words or one long one is a real search. */
    private fun specificEnough(q: String): Boolean {
        val w = q.split(' ').filter { it.isNotBlank() }
        return w.size >= 2 || (w.size == 1 && w[0].length >= 6)
    }

    /** Whole lines, best first, until [max] words; a line that doesn't fit is cut short only if it is the first. */
    private fun takeWords(lines: List<List<String>>, max: Int): String {
        val out = mutableListOf<String>()
        for (w in lines) {
            val fresh = w.filter { word -> out.none { it.equals(word, ignoreCase = true) } }
            if (out.isEmpty()) out += fresh.take(max)
            else if (out.size + fresh.size <= max) out += fresh
        }
        return out.joinToString(" ")
    }
}
