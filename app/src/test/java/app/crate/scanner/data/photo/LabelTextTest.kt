package app.crate.scanner.data.photo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LabelTextTest {
    private fun line(t: String, c: Float = 0.9f, top: Int = 0, left: Int = 0) = TextLine(t, c, top, left)

    @Test fun cleansWhitespaceAndDropsNoise() {
        assertEquals("NODATA 02", LabelText.clean("  NODATA\n 02 "))
        assertFalse(LabelText.useful("®"))
        assertFalse(LabelText.useful("A ."))
        assertTrue(LabelText.useful("A1"))
    }

    @Test fun clearestTurnLeadsInReadingOrder() {
        val upright = Reading(0, listOf(line("OK COMPUTER", top = 50), line("PARLOPHONE", top = 10), line("Side A", top = 50, left = 300)))
        val sideways = Reading(90, listOf(line("Xq", c = 0.3f)))
        assertEquals(listOf("PARLOPHONE", "OK COMPUTER", "Side A"), LabelText.merge(listOf(sideways, upright)).map { it.text })
    }

    @Test fun addsTextOnlyAnotherTurnCouldRead() {
        val upright = Reading(0, listOf(line("PARLOPHONE"), line("OK COMPUTER", top = 40)))
        val side = Reading(90, listOf(line("NODATA 02", c = 0.8f), line("garble", c = 0.2f)))
        val found = LabelText.merge(listOf(upright, side))
        assertEquals(listOf("PARLOPHONE", "OK COMPUTER", "NODATA 02"), found.map { it.text })
        assertEquals(90, found.last().rotation)
    }

    @Test fun sameTextFromTwoTurnsIsKeptOnce() {
        val a = Reading(0, listOf(line("Cat. No: NODATA 02")))
        val b = Reading(180, listOf(line("CAT NO NODATA02", c = 0.95f)))
        assertEquals(1, LabelText.merge(listOf(a, b)).size)
    }

    @Test fun longerSurerReadReplacesAFragment() {
        val a = Reading(0, listOf(line("7243 8 55229", c = 0.7f), line("Radiohead", top = 30), line("Parlophone", top = 60)))
        val b = Reading(90, listOf(line("7243 8 55229 2 5", c = 0.9f)))
        val found = LabelText.merge(listOf(a, b))
        assertEquals("7243 8 55229 2 5", found.first().text)
        assertEquals(3, found.size)
    }

    @Test fun anglesRoundToQuarterTurns() {
        assertEquals(0, LabelText.turnOf(12f))
        assertEquals(90, LabelText.turnOf(84f))
        assertEquals(270, LabelText.turnOf(-90f))
        assertEquals(180, LabelText.turnOf(-178f))
        assertEquals(0, LabelText.turnOf(-30f))
    }

    @Test fun nothingReadGivesNothing() {
        assertEquals(emptyList<FoundLine>(), LabelText.merge(listOf(Reading(0, emptyList()), Reading(90, listOf(line("·"))))))
    }
}
