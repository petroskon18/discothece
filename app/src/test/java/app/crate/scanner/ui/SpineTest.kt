package app.crate.scanner.ui

import app.crate.scanner.data.local.FormatRef
import app.crate.scanner.ui.library.isMostlyCjk
import app.crate.scanner.ui.library.spineSpec
import app.crate.scanner.ui.library.spineUppercase
import app.crate.scanner.ui.library.toVerticalLines
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpineTest {
    @Test fun `greek capitals drop accents, other scripts keep them`() {
        assertEquals("ΦΟΙΒΟΣ ΔΕΛΗΒΟΡΙΑΣ", spineUppercase("Φοίβος Δεληβοριάς"))
        assertEquals("ΠΑΝΑΓΙΩΤΗΣ", spineUppercase("Παναγιώτης"))
        assertEquals("BJÖRK", spineUppercase("Björk"))
        assertEquals("CAFÉ TACVBA", spineUppercase("Café Tacvba"))
    }

    @Test fun `detects mostly-CJK text`() {
        assertTrue(isMostlyCjk("セキトオ・シゲオ"))
        assertTrue(isMostlyCjk("華麗なるエレクトーン (ザ"))
        assertFalse(isMostlyCjk("Anime"))
        assertFalse(isMostlyCjk("Φοίβος"))
    }

    @Test fun `vertical lines use vertical punctuation`() {
        assertEquals("エ\nレ\nク\nト\n︱\nン", toVerticalLines("エレクトーン"))
        assertEquals("︵\nザ\n︶", toVerticalLines("(ザ)"))
    }

    @Test fun `spine size follows format`() {
        val lp = listOf(FormatRef("Vinyl", 1, listOf("LP", "Album"), null))
        val dlp = listOf(FormatRef("Vinyl", 2, listOf("LP"), null))
        val single = listOf(FormatRef("Vinyl", 1, listOf("7\"", "Single"), null))
        val cd = listOf(FormatRef("CD", 1, listOf("Album"), null))
        assertEquals(1f, spineSpec(lp).heightFraction)
        assertTrue(spineSpec(dlp).widthDp > spineSpec(lp).widthDp)
        assertEquals(0.58f, spineSpec(single).heightFraction)
        assertEquals(0.46f, spineSpec(cd).heightFraction)
    }
}
