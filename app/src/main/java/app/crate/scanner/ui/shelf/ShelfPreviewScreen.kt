package app.crate.scanner.ui.shelf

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crate.scanner.data.local.ShelfItem
import app.crate.scanner.ui.common.rotatedQuarter
import app.crate.scanner.ui.theme.CatalogueStyle
import app.crate.scanner.ui.theme.LocalShelfColors
import app.crate.scanner.ui.theme.Palette
import coil3.compose.AsyncImage

private val ShelfHeight = 300.dp
private val Fallback = Color(0xFF3B3632)

@Composable
fun ShelfPreviewScreen(onBack: () -> Unit, onOpen: (Long) -> Unit, vm: ShelfPreviewViewModel = hiltViewModel()) {
    val items by vm.items.collectAsStateWithLifecycle()
    var covers by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val shelf = LocalShelfColors.current

    Column(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding()) {
        TextButton(onClick = onBack, modifier = Modifier.padding(start = 12.dp, top = 8.dp).heightIn(min = 48.dp)) { Text("Back") }
        Column(Modifier.padding(horizontal = 24.dp)) {
            Text("Library", style = MaterialTheme.typography.headlineLarge, color = colors.onBackground)
            Spacer(Modifier.height(4.dp))
            Text(
                "Design preview, using your wantlist",
                style = CatalogueStyle,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                ModeTab("Shelf", selected = !covers) { covers = false }
                ModeTab("Covers", selected = covers) { covers = true }
            }
        }
        Spacer(Modifier.height(28.dp))

        val list = items
        when {
            list == null -> Unit
            list.isEmpty() -> Text(
                "Nothing on the wantlist to show yet.",
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            covers -> CoverGrid(list, onOpen)
            else -> Column {
                Box(
                    Modifier.padding(horizontal = 24.dp)
                        .background(shelf.brass, MaterialTheme.shapes.extraSmall)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text("WANTLIST · ${list.size}", style = MaterialTheme.typography.labelMedium, color = shelf.onBrass)
                }
                Spacer(Modifier.height(14.dp))
                Shelf(list, onOpen)
            }
        }
    }
}

@Composable
private fun ModeTab(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.heightIn(min = 48.dp).clickable(role = Role.Tab, onClick = onClick),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            color = if (selected) colors.onBackground else colors.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Box(Modifier.width(24.dp).height(2.dp).background(if (selected) colors.primary else Color.Transparent))
    }
}

@Composable
private fun Shelf(items: List<ShelfItem>, onOpen: (Long) -> Unit) {
    val shelf = LocalShelfColors.current
    Column {
        LazyRow(
            Modifier.fillMaxWidth().height(ShelfHeight),
            contentPadding = PaddingValues(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            items(items, key = { it.release.id }) { Spine(it, onOpen) }
        }
        // The shelf board, with a soft shadow beneath. Flat, no wood.
        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(5.dp).background(shelf.rule))
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(10.dp)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.18f), Color.Transparent))),
        )
    }
}

@Composable
private fun Spine(item: ShelfItem, onOpen: (Long) -> Unit) {
    val r = item.release
    val spec = spineSpec(r.formats)
    val base = item.spineArgb?.let { Color(it) } ?: Fallback
    val ink = if (base.luminance() > 0.45f) Palette.Ink else Palette.Bone
    Box(
        Modifier
            .width(spec.widthDp.dp)
            .fillMaxHeight(spec.heightFraction)
            .background(base, RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
            .drawBehind {
                // A hairline highlight on the left edge and shade on the right: reads as a sleeve, not a bar.
                drawLine(Color.White.copy(alpha = 0.14f), Offset(1f, 0f), Offset(1f, size.height), strokeWidth = 2f)
                drawLine(Color.Black.copy(alpha = 0.18f), Offset(size.width - 1f, 0f), Offset(size.width - 1f, size.height), strokeWidth = 2f)
            }
            .clickable(role = Role.Button) { onOpen(r.id) }
            .semantics { contentDescription = "${r.artist}, ${r.title}${if (r.year > 0) ", ${r.year}" else ""}" },
        contentAlignment = Alignment.TopCenter,
    ) {
        if (isMostlyCjk(r.artist + r.title)) {
            // Japanese/Chinese spines: characters stay upright, read top to bottom.
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(toVerticalLines(r.artist)) }
                    append("\n\u3000\n")
                    withStyle(SpanStyle(color = ink.copy(alpha = 0.85f))) { append(toVerticalLines(r.title)) }
                },
                style = MaterialTheme.typography.labelMedium.copy(lineHeight = 15.sp),
                color = ink,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        } else {
            Row(
                Modifier.rotatedQuarter().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    spineUppercase(r.artist),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = ink,
                    maxLines = 1,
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
private fun CoverGrid(items: List<ShelfItem>, onOpen: (Long) -> Unit) {
    val colors = MaterialTheme.colorScheme
    LazyVerticalGrid(
        columns = GridCells.Adaptive(104.dp),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        items(items, key = { it.release.id }) { item ->
            val r = item.release
            Column(Modifier.clickable(role = Role.Button) { onOpen(r.id) }) {
                AsyncImage(
                    model = r.coverImage.ifBlank { r.thumb },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f)
                        .shadow(4.dp, MaterialTheme.shapes.extraSmall)
                        .background(item.spineArgb?.let { Color(it) } ?: colors.surfaceVariant),
                )
                Spacer(Modifier.height(8.dp))
                Text(r.title, style = MaterialTheme.typography.titleMedium, color = colors.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(r.artist, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
