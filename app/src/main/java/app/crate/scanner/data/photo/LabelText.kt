package app.crate.scanner.data.photo

/** One line of text as ML Kit read it, in the reading's own (rotated) coordinates. */
data class TextLine(val text: String, val confidence: Float, val top: Int, val left: Int)

/** The lines that run at about [rotation] degrees (0, 90, 180 or 270). */
data class Reading(val rotation: Int, val lines: List<TextLine>)

/** A line kept for the user (and, from Phase 11, for building Discogs searches). */
data class FoundLine(val text: String, val confidence: Float, val rotation: Int)

/**
 * Centre labels print text at every angle (title across, catalogue number up the side). ML Kit
 * reads them all; lines are grouped by the angle they run at and merged here: the group with the
 * most readable text leads in reading order, then the others, with stray marks and repeats
 * dropped. Pure Kotlin so it can be unit-tested.
 */
object LabelText {
    /** Lines at a different angle from the main text must be this sure; label art is often read as text. */
    const val OTHER_TURN_MIN_CONFIDENCE = 0.6f

    /** ML Kit's line angle (degrees, either sign) to the nearest quarter turn. */
    fun turnOf(angle: Float): Int = ((Math.round(angle / 90f) * 90) % 360 + 360) % 360

    fun clean(s: String): String = s.replace(Regex("\\s+"), " ").trim()

    /** At least two letters or digits: drops stray marks, rims of logos, single letters. */
    fun useful(s: String): Boolean = s.count { it.isLetterOrDigit() } >= 2

    /** Letters and digits only, lower case: "Cat. No: NODATA 02" and "CAT NO NODATA02" match. */
    fun key(s: String): String = s.filter { it.isLetterOrDigit() }.lowercase()

    /** How much readable text a turn produced, weighted by how sure ML Kit was. */
    fun score(r: Reading): Float =
        r.lines.filter { useful(it.text) }.sumOf { (it.text.count(Char::isLetterOrDigit) * it.confidence).toDouble() }.toFloat()

    fun merge(readings: List<Reading>): List<FoundLine> {
        val ranked = readings.sortedByDescending(::score)
        val out = mutableListOf<FoundLine>()
        ranked.forEachIndexed { i, reading ->
            val lines = reading.lines
                .map { it.copy(text = clean(it.text)) }
                .filter { useful(it.text) && (i == 0 || it.confidence >= OTHER_TURN_MIN_CONFIDENCE) }
                .sortedWith(compareBy({ it.top }, { it.left }))
            for (l in lines) {
                val k = key(l.text)
                val same = out.indexOfFirst { key(it.text).let { e -> e.contains(k) || k.contains(e) } }
                when {
                    same < 0 -> out += FoundLine(l.text, l.confidence, reading.rotation)
                    // A longer, at-least-as-sure read of the same text replaces the shorter one in place.
                    k.length > key(out[same].text).length && l.confidence >= out[same].confidence ->
                        out[same] = FoundLine(l.text, l.confidence, reading.rotation)
                }
            }
        }
        return out
    }
}
