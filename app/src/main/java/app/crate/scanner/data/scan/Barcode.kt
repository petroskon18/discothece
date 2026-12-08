package app.crate.scanner.data.scan

/** The retail barcode symbologies the scanner reads. */
enum class Symbology { EAN13, EAN8, UPCA, UPCE, Unknown }

/**
 * A barcode in canonical form.
 * [code] is the comparison key: GTIN-13 for UPC-A/EAN-13 (UPC-A gets a leading zero, UPC-E is
 * expanded first), the 8 digits for EAN-8. [raw] is what was read, digits only.
 */
data class NormalizedBarcode(val code: String, val raw: String, val symbology: Symbology, val checkDigitOk: Boolean)

object Barcode {

    /** Digits only: strips spaces, dashes and anything else a person or a sleeve adds. */
    fun digits(input: String): String = input.filter { it in '0'..'9' }

    /**
     * Returns null when the input can't be a retail barcode (wrong length after cleaning).
     * [hint] comes from the camera decoder; it settles the EAN-8 / UPC-E ambiguity of 8 digits.
     */
    fun normalize(input: String, hint: Symbology = Symbology.Unknown): NormalizedBarcode? {
        val d = digits(input)
        return when (d.length) {
            13 -> NormalizedBarcode(d, d, if (d[0] == '0') Symbology.UPCA else Symbology.EAN13, checkOk(d))
            12 -> NormalizedBarcode("0$d", d, Symbology.UPCA, checkOk(d))
            8 -> eight(d, hint)
            else -> null
        }
    }

    private fun eight(d: String, hint: Symbology): NormalizedBarcode? {
        val upcA = expandUpcE(d)
        val asUpcE = upcA?.let { NormalizedBarcode("0$it", d, Symbology.UPCE, checkOk(it)) }
        val asEan8 = NormalizedBarcode(d, d, Symbology.EAN8, checkOk(d))
        return when (hint) {
            Symbology.UPCE -> asUpcE ?: asEan8
            Symbology.EAN8 -> asEan8
            // Typed or injected: prefer whichever reading has a valid check digit, EAN-8 first.
            else -> when {
                asEan8.checkDigitOk -> asEan8
                asUpcE?.checkDigitOk == true -> asUpcE
                else -> asEan8
            }
        }
    }

    /** GTIN check digit (weights 3,1,3,… from the right of the body); valid for EAN-8, UPC-A, EAN-13. */
    fun checkOk(code: String): Boolean {
        if (code.length < 2 || code.any { it !in '0'..'9' }) return false
        val body = code.dropLast(1)
        var sum = 0
        for ((i, c) in body.reversed().withIndex()) sum += (c - '0') * (if (i % 2 == 0) 3 else 1)
        return (10 - sum % 10) % 10 == code.last() - '0'
    }

    /** UPC-E (number system 0/1, six digits, check) to 12-digit UPC-A; null if it isn't UPC-E shaped. */
    fun expandUpcE(upcE: String): String? {
        if (upcE.length != 8 || upcE[0] !in "01" || upcE.any { it !in '0'..'9' }) return null
        val ns = upcE[0]
        val m = upcE.substring(1, 7)
        val check = upcE[7]
        val body = when (m[5]) {
            '0', '1', '2' -> "${m[0]}${m[1]}${m[5]}0000${m[2]}${m[3]}${m[4]}"
            '3' -> "${m[0]}${m[1]}${m[2]}00000${m[3]}${m[4]}"
            '4' -> "${m[0]}${m[1]}${m[2]}${m[3]}00000${m[4]}"
            else -> "${m[0]}${m[1]}${m[2]}${m[3]}${m[4]}0000${m[5]}"
        }
        return "$ns$body$check"
    }

    /**
     * Forms to try against Discogs search, most likely first. Discogs stores barcodes as people
     * typed them, so a UPC may be listed with or without the leading zero.
     */
    fun searchVariants(b: NormalizedBarcode): List<String> = buildList {
        add(b.raw)
        add(b.code)
        if (b.code.length == 13 && b.code[0] == '0') add(b.code.substring(1))
        if (b.symbology == Symbology.UPCE) add(b.raw)
    }.distinct()
}

/**
 * Drops repeat sightings of the same code within [windowMs]. Every sighting refreshes the timer,
 * so a sleeve held in front of the camera stays one scan however long it stays there.
 */
class ScanGate(private val windowMs: Long = 4_000, private val clock: () -> Long = System::currentTimeMillis) {
    private val lastSeen = HashMap<String, Long>()

    @Synchronized
    fun isRepeat(code: String): Boolean {
        val now = clock()
        val last = lastSeen.put(code, now)
        if (lastSeen.size > 256) lastSeen.entries.removeAll { now - it.value > windowMs }
        return last != null && now - last < windowMs
    }

    @Synchronized
    fun forget(code: String) { lastSeen.remove(code) }
}
