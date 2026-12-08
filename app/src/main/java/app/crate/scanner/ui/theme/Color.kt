package app.crate.scanner.ui.theme

import androidx.compose.ui.graphics.Color

// Light: warm paper and ink. Dark: deep warm charcoal, never pure black.
internal object Palette {
    val Paper = Color(0xFFF4EFE6)
    val PaperRaised = Color(0xFFFBF8F2)
    val PaperSunken = Color(0xFFEAE3D6)
    val Ink = Color(0xFF2A2420)
    val InkSoft = Color(0xFF5E554D)   // 6.6:1 on Paper
    val Rule = Color(0xFFD8CFC0)

    val Charcoal = Color(0xFF1F1B18)
    val CharcoalRaised = Color(0xFF2A2521)
    val CharcoalSunken = Color(0xFF181512)
    val Bone = Color(0xFFEDE6DA)
    val BoneSoft = Color(0xFFB3A99C)  // 7.4:1 on Charcoal
    val RuleDark = Color(0xFF3A332D)

    // Borders of controls (text fields, empty rating marks): 3.7:1 on Paper, 4.1:1 on Charcoal (WCAG 1.4.11).
    // Dividers keep the fainter Rule colours; they're decoration.
    val ControlLine = Color(0xFF857A6E)

    // One restrained accent.
    val Oxblood = Color(0xFF7A2E2A)       // 8.3:1 on Paper
    val OxbloodLight = Color(0xFFD68A7E)  // for dark mode, 6.2:1 on Charcoal

    // Flat brass for shelf labels.
    val Brass = Color(0xFFB08D57)
    val BrassInk = Color(0xFF2A2420)
}

/** The scanner is always dark, whatever the app theme: the camera picture is the bright part. */
object ScannerColors {
    val Panel = Palette.Charcoal
    val Scrim = Color(0x99181512)
    val Ink = Palette.Bone
    val InkSoft = Palette.BoneSoft
    val Accent = Palette.OxbloodLight
    val Mark = Palette.Bone
}
