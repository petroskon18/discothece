package app.crate.scanner.ui.library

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
