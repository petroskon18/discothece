package app.crate.scanner.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.crate.scanner.ui.common.rotatedQuarter
import app.crate.scanner.ui.theme.LocalShelfColors
import app.crate.scanner.ui.theme.Palette
import coil3.compose.AsyncImage

val ShelfHeight = 300.dp
private val Fallback = Color(0xFF3B3632)

/** Flat brass plate with the folder name. */
@Composable
fun BrassLabel(text: String, modifier: Modifier = Modifier) {
    val shelf = LocalShelfColors.current
    Box(modifier.background(shelf.brass, MaterialTheme.shapes.extraSmall).padding(horizontal = 8.dp, vertical = 3.dp)) {
        Text(text.uppercase(), style = MaterialTheme.typography.labelMedium, color = shelf.onBrass, maxLines = 1)
    }
}

/** A horizontally scrolling row of spines standing on a board. */
@Composable
fun ShelfRow(
    entries: List<ShelfEntry>,
    onOpen: (Long) -> Unit,
    onNeedColor: (Long, String) -> Unit,
    height: Dp = ShelfHeight,
) {
    val shelf = LocalShelfColors.current
    Column {
        LazyRow(
            Modifier.fillMaxWidth().height(height),
            contentPadding = PaddingValues(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            items(entries, key = { it.key }) { Spine(it, onOpen, onNeedColor) }
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(5.dp).background(shelf.rule))
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(10.dp)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.18f), Color.Transparent))),
        )
    }
}

@Composable
fun Spine(entry: ShelfEntry, onOpen: (Long) -> Unit, onNeedColor: (Long, String) -> Unit) {
    val r = entry.release
    if (entry.argb == null) LaunchedEffect(r.id) { onNeedColor(r.id, r.coverImage) }
    val spec = spineSpec(r.formats)
    val sc = remember(entry.argb) { spineColors(entry.argb?.let { Color(it) } ?: Fallback, Palette.Ink, Palette.Bone) }
    val base = sc.background
    val ink = sc.ink
    Box(
        Modifier
            .width(spec.widthDp.dp)
            .fillMaxHeight(spec.heightFraction)
            .background(base, RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
            .drawBehind {
                drawLine(Color.White.copy(alpha = 0.14f), Offset(1f, 0f), Offset(1f, size.height), strokeWidth = 2f)
                drawLine(Color.Black.copy(alpha = 0.18f), Offset(size.width - 1f, 0f), Offset(size.width - 1f, size.height), strokeWidth = 2f)
            }
            .clickable(role = Role.Button) { onOpen(r.id) }
            .semantics { contentDescription = "${r.artist}, ${r.title}${if (r.year > 0) ", ${r.year}" else ""}" },
        contentAlignment = Alignment.TopCenter,
    ) {
        if (isMostlyCjk(r.artist + r.title)) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(toVerticalLines(r.artist)) }
                    append("\n　\n")
                    withStyle(SpanStyle(color = ink.copy(alpha = 0.85f))) { append(toVerticalLines(r.title)) }
                },
                style = MaterialTheme.typography.labelMedium.copy(lineHeight = 15.sp),
                color = ink,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        } else {
            Row(Modifier.rotatedQuarter().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    spineUppercase(r.artist),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = ink,
                    maxLines = 1,
                    // Without this a two-word name wraps and the second word vanishes ("MICHAEL").
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "  ${r.title}",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Normal),
                    color = ink.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun CoverTile(entry: ShelfEntry, onOpen: (Long) -> Unit, onNeedColor: (Long, String) -> Unit) {
    val r = entry.release
    val colors = MaterialTheme.colorScheme
    if (entry.argb == null) LaunchedEffect(r.id) { onNeedColor(r.id, r.coverImage) }
    Column(
        Modifier.clickable(role = Role.Button) { onOpen(r.id) }
            .semantics(mergeDescendants = true) {},
    ) {
        AsyncImage(
            model = r.coverImage.ifBlank { r.thumb },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f)
                .shadow(4.dp, MaterialTheme.shapes.extraSmall)
                .background(entry.argb?.let { Color(it) } ?: colors.surfaceVariant),
        )
        Spacer(Modifier.height(8.dp))
        Text(r.title, style = MaterialTheme.typography.titleMedium, color = colors.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(r.artist, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
