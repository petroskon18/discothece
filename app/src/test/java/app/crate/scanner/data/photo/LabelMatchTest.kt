package app.crate.scanner.data.photo

import app.crate.scanner.data.remote.SearchResultDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lines are real reads from the Pixel 9 (Phase 10 test images), typos included. */
class LabelMatchTest {
    private fun l(t: String, c: Float) = FoundLine(t, c, 0)

    private val rideLonesomeLabel = listOf(
        l("NO. 1", 0.60f), l("33 RPM", 0.86f), l("RIDE LONESOME", 0.81f),
        l("(c); IN THE NIGHT (2:58) (d; FAILED WORDS (3.29)", 0.71f),
        l("(e); BLEED (3:17) (0: DISAPPEARING ACT (3:00)", 0.80f),
        l("(g); FOR YOUR LOVE (3:42)", 0.74f), l("MICROG GROG", 0.47f), l("BECK", 0.90f), l("PLAYING", 0.63f), l("333)", 0.43f),
    )
    private val mezzanineBack = listOf(
        l("Angel", 0.75f), l("Teardrop", 0.83f), l("Mezzanine", 0.85f), l("Group Four", 0.81f),
        l("7243 8 45599 2 2", 0.84f), l("inthe Uned States to Vigin Reconds America, in Al ghts", 0.48f),
    )
    private val darkSideBack = listOf(
        l("7460012", 0.80f), l("Pink Floyd", 0.77f), l("The Dark Side 0f The Moon", 0.80f), l("35", 0.67f),
        l("Any Colour You Like", 0.78f), l("6 Money 6 Us And Them ?", 0.73f),
        l("Al icbts of the producer ant of the.owneot the recgrded work resenved Ueaathosed conying", 0.56f),
        l("BIEMISIAE STEREO", 0.63f), l("MADE IN ITALY", 0.67f), l("DIGITAL MASTERING", 0.81f),
    )

    @Test fun barcodeInTheTextIsFoundAndNotTakenForACatno() {
        val c = LabelClues.of(mezzanineBack)
        assertEquals(listOf("724384559922"), c.barcodes)
        assertTrue(c.catnos.isEmpty())
    }

    @Test fun catnosWithLettersAndBareNumbers() {
        assertEquals(listOf("XLLP 520"), LabelClues.of(listOf(l("XLLP 520", 0.78f))).catnos)
        assertEquals(listOf("7460012"), LabelClues.of(darkSideBack).catnos)
        // Times, speeds, side numbers and years are not catalogue numbers.
        assertTrue(LabelClues.of(rideLonesomeLabel).catnos.isEmpty())
        assertTrue(LabelClues.of(listOf(l("SIDE 2  1998  45 RPM  (4:17)", 0.9f))).catnos.isEmpty())
    }

    @Test fun unsureNumbersAreLeftOut() {
        assertTrue(LabelClues.of(listOf(l("SHVL 804", 0.4f), l("10612S72", 0.37f))).catnos.isEmpty())
    }

    @Test fun queriesUseSureWordsWithoutSmallPrintOrTimes() {
        val q = LabelClues.of(rideLonesomeLabel).queries
        assertEquals("BECK RIDE LONESOME BLEED DISAPPEARING ACT", q.first())
        assertTrue(q.none { "MICROG" in it || "RPM" in it || "PLAYING" in it })
        // Fallbacks get shorter; a lone short word ("BECK") is too vague to search.
        assertEquals("BECK RIDE LONESOME", q[1])
        assertTrue("BECK" !in q)
    }

    @Test fun smallPrintAndPressingNotesAreNotSearched() {
        val q = LabelClues.of(darkSideBack).queries
        assertTrue(q.none { "MASTERING" in it.uppercase() || "ITALY" in it.uppercase() || "STEREO" in it.uppercase() })
        assertEquals("Dark Side Moon Pink Floyd", q.first())
    }

    @Test fun trackNumbersStuckToWordsAreDropped() {
        assertEquals(listOf("RUMOUR", "HAS"), LabelClues.searchWords("2RUMOUR HAS IT"))
        assertEquals(listOf("BLEED", "DISAPPEARING", "ACT"), LabelClues.searchWords("(e); BLEED (3:17) (0: DISAPPEARING ACT (3:00)"))
    }

    @Test fun aMisreadWordInOneLineStillLeavesAPairThatWorks() {
        val adele = listOf(l("LOVESONG", 0.81f), l("A SET FIRE TO THE RAN", 0.71f), l("2RUMOUR HAS IT", 0.72f), l("SOMEONE LKE YOU", 0.72f))
        assertTrue("LOVESONG RUMOUR HAS" in LabelClues.of(adele).queries)
    }

    @Test fun aCatnoLineIsNotAlsoSearchedAsWords() {
        assertTrue(LabelClues.of(listOf(l("XLLP 520", 0.78f))).queries.isEmpty())
    }

    @Test fun nothingUsableMeansNothingToSearch() {
        assertTrue(LabelClues.of(listOf(l("MAA", 0.73f), l("DIOS", 0.38f))).isEmpty)
        assertTrue(LabelClues.of(listOf(l("0000", 0.38f), l("e det", 0.47f))).isEmpty)
    }

    private fun r(id: Long, title: String, catno: String, label: String = "") =
        SearchResultDto(id = id, title = title, catno = catno, label = listOf(label))

    @Test fun catnoMatchesIgnoringSpacingAndAcceptsFragments() {
        assertTrue(LabelMatch.catnoMatches("XLLP520", "XLLP 520"))
        assertTrue(LabelMatch.catnoMatches("CDP 7 46001 2", "7460012"))
        assertFalse(LabelMatch.catnoMatches("XL1138LP", "XLLP 520"))
        assertFalse(LabelMatch.catnoMatches("ABC 520", "520"))
    }

    @Test fun theRecordInThePhotoBeatsOneThatOnlySharesTheNumber() {
        val clues = LabelClues.of(darkSideBack)
        val aznavour = r(1, "Charles Aznavour - Grandes Sucessos", "746.0012")
        val floyd = r(2, "Pink Floyd - The Dark Side Of The Moon", "CDP 7460012", "EMI")
        val otherFloyd = r(3, "Pink Floyd - The Dark Side Of The Moon", "PFRLP8")
        val found = LabelMatch.collect(listOf(Source.Catno("7460012") to listOf(aznavour, floyd), Source.Text to listOf(otherFloyd, floyd)))
        val ranked = LabelMatch.rank(found, clues)
        assertEquals(listOf(2L, 3L, 1L), ranked.map { it.result.id })
        assertTrue(ranked.first().reasons.any { it.startsWith("Cat. no.") })
        assertTrue("Artist and title in the photo" in ranked.first().reasons)
    }

    @Test fun ocrSlipsStillCountAsSeen() {
        val words = LabelClues.of(listOf(l("SOMEONE LKE YOU", 0.72f), l("Biack MiIk", 0.6f))).words
        assertEquals(1.0, LabelMatch.seen("Someone Like You", words), 0.0)
        assertEquals(0.0, LabelMatch.seen("Adele", words), 0.0)
    }

    @Test fun fallbackResultsNeedTheirNamesInThePhoto() {
        val adele = LabelClues.of(listOf(l("LOVESONG", 0.81f), l("A SET FIRE TO THE RAN", 0.72f), l("SOMEONE LKE YOU", 0.72f)))
        assertFalse(LabelMatch.credible(r(1, "Willie Colón - Set Fire To Me", "X 1"), adele))
        assertTrue(LabelMatch.credible(r(2, "Adele (3) - Someone Like You", "X 2"), adele))
        assertTrue(LabelMatch.credible(r(3, "Adele (3) - 21", "XLLP 520"), LabelClues.of(listOf(l("XLLP 520", 0.8f)))))
    }

    @Test fun barcodeHitRanksFirst() {
        val clues = LabelClues.of(mezzanineBack)
        val cd = r(1, "Massive Attack - Mezzanine", "7243 8 45599 2 2")
        val lp = r(2, "Massive Attack - Mezzanine", "WBRLP4")
        val ranked = LabelMatch.rank(LabelMatch.collect(listOf(Source.Text to listOf(lp), Source.Barcode to listOf(cd))), clues)
        assertEquals(1L, ranked.first().result.id)
        assertEquals("Barcode matches", ranked.first().reasons.first())
    }

    @Test fun aPhotoIsNamedInTheCrateByItsCatnoElseItsWords() {
        val spine = listOf(l("XLLP 520", 0.78f))
        assertEquals("XLLP 520", LabelClues.of(spine).summary(spine))
        assertEquals("BECK RIDE LONESOME", LabelClues.of(rideLonesomeLabel).summary(rideLonesomeLabel))
        val none = listOf(l("e det", 0.4f))
        assertEquals("e det", LabelClues.of(none).summary(none))
        assertEquals("Label photo", LabelClues.of(emptyList()).summary(emptyList()))
    }
}
