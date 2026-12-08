package app.crate.scanner.ui.release

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crate.scanner.data.local.CopyNoteRow
import app.crate.scanner.data.local.CopyRow
import app.crate.scanner.data.local.ReleaseEntity
import app.crate.scanner.data.local.WantEntity
import app.crate.scanner.ui.library.BrassLabel
import java.text.DateFormat
import java.util.Date
import app.crate.scanner.data.remote.ReleaseDto
import app.crate.scanner.data.sync.displayArtist
import app.crate.scanner.data.sync.formatSummary
import app.crate.scanner.data.sync.stripDisambiguation
import app.crate.scanner.ui.common.rememberReduceMotion
import app.crate.scanner.ui.theme.CatalogueStyle
import app.crate.scanner.ui.theme.LocalShelfColors
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun ReleaseScreen(onBack: () -> Unit, vm: ReleaseViewModel = hiltViewModel()) {
    val item by vm.item.collectAsStateWithLifecycle()
    val detail by vm.detail.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val copies by vm.copies.collectAsStateWithLifecycle()
    val copyNotes by vm.copyNotes.collectAsStateWithLifecycle()
    val want by vm.want.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val r = item?.release

    Column(
        Modifier.fillMaxSize().background(colors.background).safeDrawingPadding().verticalScroll(rememberScrollState()),
    ) {
        TextButton(onClick = onBack, modifier = Modifier.padding(start = 12.dp, top = 8.dp).heightIn(min = 48.dp)) { Text("Back") }
        if (r == null) return@Column
        Spacer(Modifier.height(8.dp))
        RecordHero(
            coverUrl = r.coverImage.ifBlank { r.thumb },
            labelColor = item?.spineArgb?.let { Color(it) } ?: colors.primary,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        Spacer(Modifier.height(28.dp))
        Column(Modifier.padding(horizontal = 24.dp)) {
            Header(r, detail)
            Spacer(Modifier.height(28.dp))
            Ownership(copies, copyNotes, want)
            val d = detail
            when {
                d != null -> Body(d)
                loading -> Muted("Fetching tracklist and credits…")
                else -> Muted("Tracklist and credits aren't available offline yet.")
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

/** The cover, with the record sliding a little way out of its sleeve to the right. */
@Composable
private fun RecordHero(coverUrl: String, labelColor: Color, modifier: Modifier = Modifier) {
    val reduceMotion = rememberReduceMotion()
    val slide = remember { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduceMotion) {
            delay(120)
            slide.animateTo(1f, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessVeryLow))
        }
    }
    val bg = MaterialTheme.colorScheme.background
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val cover = maxWidth * 0.80f
        val travel = (maxWidth - cover).coerceAtLeast(0.dp)
        val travelPx = with(LocalDensity.current) { travel.toPx() }
        Box(Modifier.size(cover)) {
            Canvas(
                Modifier.size(cover).padding(6.dp)
                    .offset { IntOffset((travelPx * slide.value).roundToInt(), 0) },
            ) {
                val radius = size.minDimension / 2
                val c = center
                drawCircle(Color(0xFF141210), radius, c)
                drawCircle(Color.White.copy(alpha = 0.16f), radius - 1f, c, style = Stroke(width = 2f))
                var g = radius * 0.96f
                while (g > radius * 0.40f) {
                    drawCircle(Color.White.copy(alpha = 0.045f), g, c, style = Stroke(width = 1.2f))
                    g -= radius * 0.035f
                }
                drawCircle(labelColor, radius * 0.33f, c)
                drawCircle(Color.Black.copy(alpha = 0.12f), radius * 0.33f, c, style = Stroke(width = 2f))
                drawCircle(bg, radius * 0.028f, c)
            }
            AsyncImage(
                model = coverUrl,
                contentDescription = "Cover",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(cover)
                    .shadow(10.dp, MaterialTheme.shapes.extraSmall)
                    .background(labelColor),
            )
        }
    }
}

@Composable
private fun Header(r: ReleaseEntity, d: ReleaseDto?) {
    val colors = MaterialTheme.colorScheme
    Text(d?.title ?: r.title, style = MaterialTheme.typography.headlineLarge, color = colors.onBackground)
    Spacer(Modifier.height(6.dp))
    Text(d?.let { displayArtist(it.artists) } ?: r.artist, style = MaterialTheme.typography.titleMedium, color = colors.onBackground)
    Spacer(Modifier.height(12.dp))
    val label = r.labels.firstOrNull()
    val year = (d?.year ?: r.year).takeIf { it > 0 }?.toString()
    Text(
        listOfNotNull(label?.name, label?.catno?.takeIf { it.isNotBlank() && it != "none" }, year, d?.country)
            .joinToString(" · "),
        style = CatalogueStyle,
        color = colors.onSurfaceVariant,
    )
    Spacer(Modifier.height(4.dp))
    Text(d?.let { formatSummary(it.formats) } ?: r.formatSummary, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
    val tags = (d?.genres ?: r.genres) + (d?.styles ?: r.styles)
    if (tags.isNotEmpty()) {
        Spacer(Modifier.height(4.dp))
        Text(tags.distinct().joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
    }
    d?.identifiers?.firstOrNull { it.type == "Barcode" }?.let {
        Spacer(Modifier.height(4.dp))
        Text("Barcode  ${it.value}", style = CatalogueStyle, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun Body(d: ReleaseDto) {
    val colors = MaterialTheme.colorScheme
    val shelf = LocalShelfColors.current
    if (d.tracklist.isNotEmpty()) {
        Section("Tracklist")
        d.tracklist.forEach { t ->
            if (t.type == "heading") {
                Text(t.title, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
            } else {
                Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
                    Text(t.position, style = CatalogueStyle, color = colors.onSurfaceVariant, modifier = Modifier.width(44.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.title, style = MaterialTheme.typography.bodyLarge, color = colors.onBackground)
                        if (t.artists.isNotEmpty()) {
                            Text(displayArtist(t.artists), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                        }
                    }
                    Text(t.duration, style = CatalogueStyle, color = colors.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.padding(start = 12.dp))
                }
                HorizontalDivider(color = shelf.rule.copy(alpha = 0.6f))
            }
        }
        Spacer(Modifier.height(32.dp))
    }

    val credits = remember(d) { groupCredits(d) }
    if (credits.isNotEmpty()) {
        Section("Credits")
        var all by rememberSaveable { mutableStateOf(false) }
        val shown = if (all) credits else credits.take(8)
        shown.forEach { (role, names) ->
            Column(Modifier.padding(vertical = 6.dp)) {
                Text(role, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                Text(names, style = MaterialTheme.typography.bodyLarge, color = colors.onBackground)
            }
        }
        if (credits.size > 8) {
            TextButton(onClick = { all = !all }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (all) "Fewer credits" else "All ${credits.size} credits")
            }
        }
        Spacer(Modifier.height(32.dp))
    }

    d.notes?.takeIf { it.isNotBlank() }?.let { notes ->
        Section("Notes")
        var open by rememberSaveable { mutableStateOf(false) }
        Text(
            notes.trim(),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onBackground,
            maxLines = if (open) Int.MAX_VALUE else 6,
            overflow = TextOverflow.Ellipsis,
        )
        if (notes.length > 300) {
            TextButton(onClick = { open = !open }, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (open) "Less" else "More") }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun Muted(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** "Recorded By" → "Nikos Kollias, Vasilis Dokakis": one row per role (plus tracks), in Discogs order. */
private fun groupCredits(d: ReleaseDto): List<Pair<String, String>> =
    d.extraartists
        .groupBy { it.role + if (it.tracks.isNotBlank()) "  ·  ${it.tracks}" else "" }
        .map { (role, cs) -> role to cs.joinToString(", ") { stripDisambiguation(it.anv.ifBlank { it.name }) }.let { it } }

/** Your copies (folder, rating, date added, custom fields) and wantlist status. Editing arrives in phase 7. */
@Composable
private fun Ownership(copies: List<CopyRow>, notes: List<CopyNoteRow>, want: WantEntity?) {
    val colors = MaterialTheme.colorScheme
    val shelf = LocalShelfColors.current
    val df = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    if (copies.isNotEmpty()) {
        Section(if (copies.size == 1) "Your copy" else "Your ${copies.size} copies")
        copies.forEachIndexed { i, c ->
            Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BrassLabel(c.folderName ?: "Folder ${c.folderId}")
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (c.rating > 0) "rated ${c.rating}/5" else "not rated",
                        style = CatalogueStyle,
                        color = colors.onSurfaceVariant,
                    )
                }
                c.dateAdded?.let {
                    Spacer(Modifier.height(6.dp))
                    Text("Added ${df.format(Date(it))}", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
                notes.filter { it.instanceId == c.instanceId }.forEach { n ->
                    Row(Modifier.padding(top = 6.dp)) {
                        Text(n.fieldName, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, modifier = Modifier.width(132.dp))
                        Text(n.value, style = MaterialTheme.typography.bodyMedium, color = colors.onBackground)
                    }
                }
            }
            if (i < copies.lastIndex) HorizontalDivider(color = shelf.rule.copy(alpha = 0.6f))
        }
        Spacer(Modifier.height(32.dp))
    }
    if (want != null) {
        Section("On your wantlist")
        Text(
            listOfNotNull(
                want.dateAdded?.let { "Since ${df.format(Date(it))}" },
                want.rating.takeIf { it > 0 }?.let { "rated $it/5" },
            ).joinToString(" · ").ifBlank { "Wanted" },
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        want.notes.takeIf { it.isNotBlank() }?.let {
            Spacer(Modifier.height(4.dp))
            Text(it, style = MaterialTheme.typography.bodyLarge, color = colors.onBackground)
        }
        Spacer(Modifier.height(32.dp))
    }
}
