package app.crate.scanner.ui.common

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints

/** Lays a child out rotated 90° clockwise (spine text, read top to bottom), swapping its size. */
fun Modifier.rotatedQuarter(): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(
        Constraints(
            minWidth = 0, maxWidth = constraints.maxHeight,
            minHeight = 0, maxHeight = constraints.maxWidth,
        ),
    )
    layout(p.height, p.width) {
        p.placeWithLayer(x = (p.height - p.width) / 2, y = (p.width - p.height) / 2) { rotationZ = 90f }
    }
}
