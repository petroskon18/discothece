package app.crate.scanner.ui

import androidx.compose.ui.graphics.Color
import app.crate.scanner.ui.library.SpineColors
import app.crate.scanner.ui.library.contrast
import app.crate.scanner.ui.library.spineColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpineColorsTest {
    private val ink = Color(0xFF2A2420)
    private val bone = Color(0xFFEDE6DA)

    @Test fun everyCoverColourGetsReadableText() {
        // A sweep of hues and depths, including the awkward mid-tones.
        var worst = Float.MAX_VALUE
        for (r in 0..255 step 17) for (g in 0..255 step 17) for (b in 0..255 step 17) {
            val sc = spineColors(Color(r / 255f, g / 255f, b / 255f), ink, bone)
            worst = minOf(worst, contrast(sc.background, sc.ink))
        }
        assertTrue("worst spine contrast $worst", worst >= 4.5f)
    }

    @Test fun clearlyDarkOrLightCoversAreLeftAlone() {
        val navy = Color(0xFF14213D)
        assertEquals(SpineColors(navy, bone), spineColors(navy, ink, bone))
        val cream = Color(0xFFF3E9C6)
        assertEquals(SpineColors(cream, ink), spineColors(cream, ink, bone))
    }

    @Test fun midToneIsShadedNotReplaced() {
        val clay = Color(0xFFB0705A)
        val sc = spineColors(clay, ink, bone)
        assertTrue(contrast(sc.background, sc.ink) >= 4.5f)
        // Still recognisably the same colour: moved by at most a third of the way.
        assertTrue(kotlin.math.abs(sc.background.red - clay.red) < 0.34f)
    }
}
