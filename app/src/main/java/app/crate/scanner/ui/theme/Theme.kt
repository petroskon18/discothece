package app.crate.scanner.ui.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = Palette.Oxblood, onPrimary = Palette.PaperRaised,
    secondary = Palette.InkSoft, onSecondary = Palette.Paper,
    background = Palette.Paper, onBackground = Palette.Ink,
    surface = Palette.Paper, onSurface = Palette.Ink,
    surfaceVariant = Palette.PaperSunken, onSurfaceVariant = Palette.InkSoft,
    surfaceContainerLowest = Palette.PaperRaised,
    surfaceContainerLow = Palette.PaperRaised,
    surfaceContainer = Palette.PaperSunken,
    surfaceContainerHigh = Palette.PaperSunken,
    outline = Palette.ControlLine, outlineVariant = Palette.Rule,
    error = Palette.Oxblood,
)

private val DarkColors = darkColorScheme(
    primary = Palette.OxbloodLight, onPrimary = Palette.Charcoal,
    secondary = Palette.BoneSoft, onSecondary = Palette.Charcoal,
    background = Palette.Charcoal, onBackground = Palette.Bone,
    surface = Palette.Charcoal, onSurface = Palette.Bone,
    surfaceVariant = Palette.CharcoalRaised, onSurfaceVariant = Palette.BoneSoft,
    surfaceContainerLowest = Palette.CharcoalSunken,
    surfaceContainerLow = Palette.CharcoalRaised,
    surfaceContainer = Palette.CharcoalRaised,
    surfaceContainerHigh = Palette.CharcoalRaised,
    outline = Palette.ControlLine, outlineVariant = Palette.RuleDark,
    error = Palette.OxbloodLight,
)

/** Small, square-ish corners: covers and panels are not pills. */
private val CrateShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(3.dp),
    medium = RoundedCornerShape(4.dp),
    large = RoundedCornerShape(6.dp),
    extraLarge = RoundedCornerShape(8.dp),
)

@Immutable
data class ShelfColors(val brass: Color, val onBrass: Color, val rule: Color, val muted: Color)

val LocalShelfColors = staticCompositionLocalOf {
    ShelfColors(Palette.Brass, Palette.BrassInk, Palette.Rule, Palette.InkSoft)
}

@Composable
fun CrateTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val shelf = if (dark) ShelfColors(Palette.Brass, Palette.BrassInk, Palette.RuleDark, Palette.BoneSoft)
    else ShelfColors(Palette.Brass, Palette.BrassInk, Palette.Rule, Palette.InkSoft)
    androidx.compose.runtime.CompositionLocalProvider(LocalShelfColors provides shelf) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = CrateTypography,
            shapes = CrateShapes,
            content = content,
        )
    }
}

/** For text buttons inside a text column: the label lines up with the text above it; keep heightIn(min = 48.dp). */
val FlushButtonPadding = PaddingValues(horizontal = 0.dp, vertical = 8.dp)
