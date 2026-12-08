package app.crate.scanner.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.crate.scanner.BuildConfig
import app.crate.scanner.ui.theme.CatalogueStyle
import app.crate.scanner.ui.theme.LocalShelfColors

/** Phase 1 placeholder: shows the type, colour and shelf tokens on a real device. */
@Composable
fun HomeScreen() {
    val shelf = LocalShelfColors.current
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .padding(horizontal = 24.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(top = 48.dp)) {
            Text("Crate", style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.onBackground)
            Spacer(Modifier.height(4.dp))
            Text(
                "A quiet library for your records.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(40.dp))

            // Brass plate label, flat.
            Box(
                Modifier.background(shelf.brass, MaterialTheme.shapes.extraSmall).padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text("UNCATEGORIZED", style = MaterialTheme.typography.labelMedium, color = shelf.onBrass)
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().height(180.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                SampleSpines.forEach { (color, h) ->
                    Box(Modifier.width(22.dp).fillMaxHeight(h).background(color, MaterialTheme.shapes.extraSmall))
                }
            }
            HorizontalDivider(thickness = 2.dp, color = shelf.rule)
            Spacer(Modifier.height(32.dp))

            Text("0 in the crate", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
            Spacer(Modifier.height(8.dp))
            Text("CAT · EMI 7243 8 55229 1 8 · 1997 · UK", style = CatalogueStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            "v${BuildConfig.VERSION_NAME} · phase 1",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.align(Alignment.BottomStart).padding(bottom = 16.dp),
        )
    }
}

private val SampleSpines = listOf(
    Color(0xFF2F4A5C) to 0.92f, Color(0xFFC9B48A) to 1f, Color(0xFF7A2E2A) to 0.88f,
    Color(0xFF3B3B38) to 0.96f, Color(0xFFD9D2C3) to 0.9f, Color(0xFF5B6B4A) to 1f,
    Color(0xFF9C5B2E) to 0.86f, Color(0xFF1E2A33) to 0.94f, Color(0xFFB7A6C9) to 0.9f,
    Color(0xFF6E5A47) to 0.98f, Color(0xFFE0C35A) to 0.88f, Color(0xFF34302C) to 1f,
)
