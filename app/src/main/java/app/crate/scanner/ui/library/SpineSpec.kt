package app.crate.scanner.ui.library

import androidx.compose.ui.graphics.luminance

import app.crate.scanner.data.local.FormatRef

/** Physical-ish spine size: height follows the record size, width the number of discs. */
data class SpineSpec(val heightFraction: Float, val widthDp: Int)

fun spineSpec(formats: List<FormatRef>): SpineSpec {
    val f = formats.firstOrNull() ?: return SpineSpec(1f, 30)
    val d = f.descriptions.map { it.lowercase() }
    val name = f.name.lowercase()
    val height = when {
        name.contains("cassette") -> 0.36f
        name.contains("cd") -> 0.46f
        d.any { it == "7\"" } -> 0.58f
        d.any { it == "10\"" } -> 0.80f
        else -> 1f
    }
    val discs = formats.filter { it.name == f.name }.sumOf { it.qty }.coerceIn(1, 6)
    val base = when {
        name.contains("cassette") -> 20
        name.contains("cd") -> 22
        else -> 28
    }
    return SpineSpec(height, (base + (discs - 1) * 9).coerceAtMost(64))
}

/** Spine background and text colour, chosen so the text always reaches WCAG AA (4.5:1). */
data class SpineColors(val background: androidx.compose.ui.graphics.Color, val ink: androidx.compose.ui.graphics.Color)

fun contrast(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color): Float {
    val la = a.luminance(); val lb = b.luminance()
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}

/**
 * Takes the ink (dark or light) that contrasts more with the cover colour. Mid-tone covers can't
 * reach 4.5:1 with either, so the spine is shaded a little darker (light ink) or lighter (dark
 * ink) until it does: the cover's hue stays, only its depth shifts.
 */
fun spineColors(
    cover: androidx.compose.ui.graphics.Color,
    darkInk: androidx.compose.ui.graphics.Color,
    lightInk: androidx.compose.ui.graphics.Color,
    target: Float = 4.5f,
): SpineColors {
    val useLight = contrast(cover, lightInk) >= contrast(cover, darkInk)
    val ink = if (useLight) lightInk else darkInk
    val toward = if (useLight) androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color.White
    var bg = cover
    var step = 0
    while (contrast(bg, ink) < target && step < 20) {
        step++
        bg = androidx.compose.ui.graphics.lerp(cover, toward, step * 0.05f)
    }
    return SpineColors(bg, ink)
}
