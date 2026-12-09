package app.crate.scanner.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import app.crate.scanner.ui.theme.LocalShelfColors

// The mark in its own units: a 9 × 56 sleeve seen edge-on (the D's stem) and a record of
// radius 28 halfway out of it (the bowl), with three cut grooves and a half label.
private const val MARK_W = 37f
private const val MARK_H = 56f
private const val STEM = 9f
private const val RADIUS = 28f
private const val LABEL = 10f
private const val GROOVE = 1.35f
private val GROOVES = floatArrayOf(23.5f, 19.5f, 15.5f)

/**
 * The Discothēcē mark, drawn with the theme's colours so it works in light and dark:
 * the record takes the text colour, the grooves are cut in the background colour.
 * Same geometry as the launcher icon (res/drawable/ic_launcher_foreground.xml).
 */
@Composable
fun DiscothecaMark(height: Dp, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val record = colors.onBackground
    val cut = colors.background
    val sleeve = colors.primary
    val label = LocalShelfColors.current.brass
    Canvas(modifier.width(height * (MARK_W / MARK_H)).height(height)) {
        val u = size.height / MARK_H
        val centre = Offset(STEM * u, MARK_H / 2 * u)
        fun half(r: Float) = Pair(Offset(centre.x - r * u, centre.y - r * u), Size(2 * r * u, 2 * r * u))
        half(RADIUS).let { (o, s) -> drawArc(record, -90f, 180f, true, o, s) }
        GROOVES.forEach { r -> half(r).let { (o, s) -> drawArc(cut, -90f, 180f, false, o, s, style = Stroke(GROOVE * u)) } }
        half(LABEL).let { (o, s) -> drawArc(label, -90f, 180f, true, o, s) }
        drawRect(sleeve, Offset.Zero, Size(STEM * u, MARK_H * u))
    }
}

/** Mark and name side by side; read out as just the name. */
@Composable
fun DiscothecaSignature(markHeight: Dp, nameStyle: TextStyle, modifier: Modifier = Modifier) {
    Row(modifier.clearAndSetSemantics { contentDescription = "Discothēcē" }, verticalAlignment = Alignment.CenterVertically) {
        DiscothecaMark(markHeight)
        Spacer(Modifier.width(markHeight * 0.3f))
        Text("Discothēcē", style = nameStyle, color = MaterialTheme.colorScheme.onBackground)
    }
}
