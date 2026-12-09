package app.crate.scanner.ui.scan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crate.scanner.data.local.ScanMatchEntity
import app.crate.scanner.data.local.ScanState
import app.crate.scanner.data.scan.CrateWork
import app.crate.scanner.data.scan.isPhoto
import app.crate.scanner.data.scan.SCANNER_TEST_FOLDER
import app.crate.scanner.ui.library.BrassLabel
import app.crate.scanner.ui.theme.CatalogueStyle
import coil3.compose.AsyncImage

/** Review the crate: look-ups arrive on their own; choose pressings, fix misses, then add the lot. */
@Composable
fun CrateScreen(onBack: () -> Unit, onScan: () -> Unit, vm: CrateViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val typedMessage by vm.typedMessage.collectAsStateWithLifecycle()
    val search by vm.search.collectAsStateWithLifecycle()
    CrateContent(ui, typedMessage, search, vm, onBack, onScan)
}

/** The crate, stateless apart from what's on screen (dialogs, typing): easy to test with a fake [CrateActions]. */
@Composable
fun CrateContent(
    ui: CrateUi,
    typedMessage: String?,
    search: SearchSheet?,
    vm: CrateActions,
    onBack: () -> Unit,
    onScan: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var confirmClear by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    var picking by remember { mutableStateOf<Long?>(null) }

    Column(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text("Back") }
            Spacer(Modifier.weight(1f))
            if (ui.count(ScanState.Added) > 0) {
                // Added records are on Discogs and in the library; this only tidies the crate.
                TextButton(onClick = vm::clearAdded, modifier = Modifier.heightIn(min = 48.dp)) { Text("Clear added") }
            }
            if (ui.items.isNotEmpty()) {
                TextButton(onClick = { confirmClear = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(if (ui.count(ScanState.Added) > 0) "Empty" else "Empty the crate", color = colors.onSurfaceVariant)
                }
            }
        }
        Text("Crate", style = MaterialTheme.typography.headlineLarge, color = colors.onBackground, modifier = Modifier.padding(horizontal = 24.dp))
        Text(statusLine(ui), style = CatalogueStyle, color = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp))

        if (typing) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it.filter { c -> c.isDigit() || c == ' ' || c == '-' }.take(20) },
                    label = { Text("Barcode digits") },
                    singleLine = true,
                    textStyle = CatalogueStyle.copy(color = colors.onBackground),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { vm.type(typed) { typed = ""; typing = false } }),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                typedMessage?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.error, modifier = Modifier.padding(top = 4.dp)) }
                Row {
                    TextButton(onClick = { vm.type(typed) { typed = ""; typing = false } }, enabled = typed.isNotBlank(), modifier = Modifier.heightIn(min = 48.dp)) { Text("Add") }
                    TextButton(onClick = { typing = false; typed = "" }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel", color = colors.onSurfaceVariant) }
                }
            }
        }

        if (ui.loaded && ui.items.isEmpty()) {
            Column(Modifier.weight(1f).padding(24.dp)) {
                Text("Nothing in the crate", style = MaterialTheme.typography.headlineMedium, color = colors.onBackground)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Scan a stack of records one after another. Each barcode lands here and is looked up on Discogs, ready to add.",
                    style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp)) {
                for (section in Sections) {
                    val rows = ui.items.filter { it.state in section.states }
                    if (rows.isEmpty()) continue
                    item(key = "h-" + section.title) {
                        SectionHeader(section.title, rows.size) {
                            when (section.states.first()) {
                                ScanState.Added -> TextButton(onClick = vm::clearAdded, modifier = Modifier.heightIn(min = 48.dp)) { Text("Clear from crate") }
                                ScanState.Failed -> TextButton(onClick = vm::retryFailed, modifier = Modifier.heightIn(min = 48.dp)) { Text("Try again") }
                                else -> Unit
                            }
                        }
                    }
                    items(rows, key = { it.scan.id }) { item ->
                        CrateRow(item, ui.work, vm, onPick = { picking = item.scan.id })
                        HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = colors.outlineVariant)
                    }
                }
            }
        }

        BottomBar(ui, typing, onType = { typing = true }, onScan = onScan, onAddAll = vm::addAll)
    }

    picking?.let { id ->
        ui.items.firstOrNull { it.scan.id == id }?.let { item ->
            PressingPicker(
                item,
                onChoose = { vm.choose(id, it); picking = null },
                onSearch = { picking = null; vm.openSearch(id) },
                onDismiss = { picking = null },
            )
        } ?: run { picking = null }
    }

    search?.let { s ->
        val item = ui.items.firstOrNull { it.scan.id == s.scanId }
        SearchSheetView(s, item?.scan?.raw.orEmpty(), vm::runSearch, vm::chooseFromSearch, vm::closeSearch)
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Empty the crate?") },
            text = { Text("This removes ${ui.items.size} scanned ${plural(ui.items.size, "barcode")} from this phone. Nothing on Discogs changes.") },
            confirmButton = { TextButton(onClick = { vm.clear(); confirmClear = false }) { Text("Empty") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Keep") } },
            shape = MaterialTheme.shapes.large,
        )
    }
}

private data class Section(val title: String, val states: Set<ScanState>)

private val Sections = listOf(
    Section("Choose a pressing", setOf(ScanState.Choose)),
    Section("Not found", setOf(ScanState.NoMatch)),
    Section("Ready", setOf(ScanState.Ready)),
    Section("Looking up", setOf(ScanState.Pending)),
    Section("Adding", setOf(ScanState.Queued)),
    Section("Couldn't add", setOf(ScanState.Failed)),
    Section("Added to $SCANNER_TEST_FOLDER", setOf(ScanState.Added)),
    Section("Skipped", setOf(ScanState.Skipped)),
)

private fun statusLine(ui: CrateUi): String {
    if (!ui.loaded) return " "
    if (ui.items.isEmpty()) return "empty"
    return when (val w = ui.work) {
        is CrateWork.LookingUp -> "Looking up ${w.done} of ${w.total}…"
        is CrateWork.Adding -> "Adding ${w.done} of ${w.total} to $SCANNER_TEST_FOLDER…"
        CrateWork.Offline -> "Offline · waiting for a connection"
        CrateWork.SignedOut -> "Not signed in to Discogs"
        is CrateWork.Problem -> w.message
        CrateWork.Idle -> listOfNotNull(
            "${ui.items.size} ${plural(ui.items.size, "record")}",
            ui.count(ScanState.Ready).takeIf { it > 0 }?.let { "$it ready" },
            ui.count(ScanState.Choose).takeIf { it > 0 }?.let { "$it to choose" },
            ui.count(ScanState.NoMatch).takeIf { it > 0 }?.let { "$it not found" },
            ui.count(ScanState.Added).takeIf { it > 0 }?.let { "$it added" },
        ).joinToString(" · ")
    }
}

@Composable
private fun SectionHeader(title: String, count: Int, action: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = colors.onBackground)
        Spacer(Modifier.width(10.dp))
        Text(count.toString(), style = CatalogueStyle, color = colors.onSurfaceVariant)
        Spacer(Modifier.weight(1f))
        action()
    }
}

@Composable
private fun CrateRow(item: CrateItem, work: CrateWork, vm: CrateActions, onPick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val s = item.scan
    val chosen = item.chosen
    Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Cover(chosen?.thumb ?: item.matches.firstOrNull()?.thumb.takeIf { item.state == ScanState.Choose }, 56.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                val first = item.matches.firstOrNull()
                if (chosen != null) {
                    MatchText(chosen)
                } else if (item.state == ScanState.Choose && first != null) {
                    // Pressings of one barcode are nearly always the same album: name it, then say how many.
                    Text(first.title, style = MaterialTheme.typography.titleMedium, color = colors.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(first.artist, style = MaterialTheme.typography.bodyMedium, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (s.isPhoto) "Best of ${item.matches.size} ${plural(item.matches.size, "match")} from a photo" else "${item.matches.size} pressings share this barcode",
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                    )
                } else {
                    Text(
                        when (item.state) {
                            ScanState.Choose -> "${item.matches.size} pressings share this barcode"
                            ScanState.NoMatch -> if (s.isPhoto) "Nothing found from the photo" else "Not on Discogs under this barcode"
                            ScanState.Pending -> if (work == CrateWork.Offline) "Waiting for a connection" else "Looking up…"
                            ScanState.Skipped -> "Skipped"
                            else -> s.error ?: ""
                        },
                        style = MaterialTheme.typography.titleMedium, color = colors.onBackground,
                    )
                }
                Text(
                    buildString {
                        if (s.isPhoto) append("Photo · ")
                        append(s.raw)
                        if (s.copies > 1) append(" · ${s.copies} copies")
                        if (item.state == ScanState.Queued && s.addedCount > 0) append(" · ${s.addedCount} of ${s.copies} added")
                    },
                    style = CatalogueStyle, color = colors.onSurfaceVariant,
                )
                if (item.state == ScanState.Failed) s.error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.error) }
                if (item.owned && item.state in setOf(ScanState.Ready, ScanState.Choose)) {
                    Spacer(Modifier.height(4.dp))
                    val where = item.ownedIn.filterNotNull().distinct().joinToString(", ").ifEmpty { "your collection" }
                    Text(
                        if (item.scan.addOwned) "You own this already ($where) · adding another copy" else "You already own this · $where",
                        style = MaterialTheme.typography.bodyMedium, color = colors.primary,
                    )
                } else if (item.state == ScanState.Choose && item.ownedCandidates.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text("You own one of these pressings", style = MaterialTheme.typography.bodyMedium, color = colors.primary)
                }
            }
        }
        // Actions, by state.
        // Buttons have their own 12dp inset; line the labels up with the text column (56 + 14).
        FlowRow(Modifier.fillMaxWidth().padding(start = 58.dp), horizontalArrangement = Arrangement.Start) {
            when (item.state) {
                ScanState.Choose -> {
                    Action(if (s.isPhoto) "Choose the record" else "Choose pressing", onPick)
                    Action("Skip", muted = true) { vm.skip(s.id) }
                }
                ScanState.NoMatch -> {
                    Action("Search Discogs") { vm.openSearch(s.id) }
                    Action("Skip", muted = true) { vm.skip(s.id) }
                }
                ScanState.Ready -> {
                    val duplicateOnHold = item.owned && !s.addOwned
                    if (duplicateOnHold) Action("Add another copy") { vm.addAnotherCopy(s.id) }
                    if (item.matches.size > 1) Action(if (s.isPhoto) "Other matches" else "Other pressings", onPick)
                    if (!duplicateOnHold) {
                        Action("+1") { vm.addCopy(s.id) }
                        if (s.copies > 1) Action("−1") { vm.removeCopy(s.id) }
                    }
                    Action("Skip", muted = true) { vm.skip(s.id) }
                }
                ScanState.Skipped -> {
                    Action("Undo") { vm.lookUpAgain(s.id) }
                    Action("Remove", muted = true) { vm.remove(s.id) }
                }
                ScanState.Pending -> Action("Remove", muted = true) { vm.remove(s.id) }
                ScanState.Failed -> Action("Remove", muted = true) { vm.remove(s.id) }
                ScanState.Queued, ScanState.Added -> Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun MatchText(m: ScanMatchEntity) {
    val colors = MaterialTheme.colorScheme
    Text(m.title, style = MaterialTheme.typography.titleMedium, color = colors.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Text(m.artist, style = MaterialTheme.typography.bodyMedium, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(
        listOf(m.label, m.catno, m.country, m.year.takeIf { it > 0 }?.toString().orEmpty()).filter { it.isNotBlank() }.joinToString(" · "),
        style = CatalogueStyle, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
    if (m.format.isNotBlank()) {
        Text(m.format, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Action(label: String, onClick: () -> Unit) = Action(label, muted = false, onClick)

@Composable
private fun Action(label: String, muted: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(label, color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun Cover(url: String?, size: Dp) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(size).shadow(2.dp, MaterialTheme.shapes.extraSmall).background(colors.surfaceVariant)) {
        if (!url.isNullOrBlank()) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun BottomBar(ui: CrateUi, typing: Boolean, onType: () -> Unit, onScan: () -> Unit, onAddAll: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val adding = ui.work is CrateWork.Adding || ui.count(ScanState.Queued) > 0
    val n = ui.addable.size
    Column {
        HorizontalDivider(color = colors.outlineVariant)
        if (n > 0 || adding) {
            Button(
                onClick = onAddAll,
                enabled = n > 0 && !adding,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 12.dp).heightIn(min = 52.dp),
            ) {
                Text(
                    when {
                        adding -> (ui.work as? CrateWork.Adding)?.let { "Adding ${it.done} of ${it.total}…" } ?: "Waiting to add…"
                        else -> "Add $n to $SCANNER_TEST_FOLDER"
                    },
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!typing) TextButton(onClick = onType, modifier = Modifier.heightIn(min = 48.dp)) { Text("Type a barcode") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onScan, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (ui.items.isEmpty()) "Scan records" else "Scan more") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PressingPicker(item: CrateItem, onChoose: (Long) -> Unit, onSearch: () -> Unit, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var filter by remember { mutableStateOf("") }
    // The pressing you already own is the likeliest answer: put it first.
    val shown = remember(item.matches, item.ownedCandidates, filter) {
        item.matches.filter { matchesFilter(it, filter) }.sortedByDescending { it.releaseId in item.ownedCandidates }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = colors.background) {
        Column(Modifier.padding(horizontal = 24.dp)) {
            val photo = item.scan.isPhoto
            Text(if (photo) "Which record?" else "Which pressing?", style = MaterialTheme.typography.headlineMedium, color = colors.onBackground)
            Text(
                when {
                    filter.isNotBlank() -> "${shown.size} of ${item.matches.size} · ${item.scan.raw}"
                    photo -> "${item.matches.size} ${plural(item.matches.size, "match")} for the photo · ${item.scan.raw}"
                    else -> "${item.matches.size} releases share ${item.scan.raw}"
                },
                style = CatalogueStyle, color = colors.onSurfaceVariant,
            )
            if (item.matches.size > 6) {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    placeholder = { Text("Country, year, label, cat no, format") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onBackground),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        LazyColumn(contentPadding = PaddingValues(vertical = 12.dp)) {
            items(shown, key = { it.releaseId }) { m ->
                CandidateRow(m, owned = m.releaseId in item.ownedCandidates, selected = m.releaseId == item.scan.releaseId) { onChoose(m.releaseId) }
            }
            item {
                TextButton(onClick = onSearch, modifier = Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp)) { Text("None of these · search Discogs") }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun CandidateRow(m: ScanMatchEntity, owned: Boolean, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .background(if (selected) colors.surfaceVariant else colors.background)
            .padding(horizontal = 24.dp, vertical = 12.dp),
    ) {
        Cover(m.thumb, 72.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            MatchText(m)
            if (owned) {
                Spacer(Modifier.height(6.dp))
                BrassLabel("In your collection")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchSheetView(
    sheet: SearchSheet,
    barcode: String,
    onSearch: (String, String, String) -> Unit,
    onChoose: (ScanMatchEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var artist by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var catno by remember { mutableStateOf("") }
    val submit = { onSearch(artist, title, catno) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = colors.background) {
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Search Discogs", style = MaterialTheme.typography.headlineMedium, color = colors.onBackground)
                    Text("for $barcode", style = CatalogueStyle, color = colors.onSurfaceVariant)
                    SheetField("Artist", artist) { artist = it }
                    SheetField("Title", title) { title = it }
                    SheetField("Catalogue number", catno, mono = true, onDone = submit) { catno = it }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = submit,
                            enabled = !sheet.loading && (artist.isNotBlank() || title.isNotBlank() || catno.isNotBlank()),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text(if (sheet.loading) "Searching…" else "Search") }
                        Spacer(Modifier.width(12.dp))
                        sheet.results?.let { Text("${it.size} found", style = CatalogueStyle, color = colors.onSurfaceVariant) }
                    }
                    sheet.error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.error) }
                }
            }
            items(sheet.results.orEmpty(), key = { it.releaseId }) { m ->
                CandidateRow(m, owned = false, selected = false) { onChoose(m) }
            }
        }
    }
}

@Composable
private fun SheetField(label: String, value: String, mono: Boolean = false, onDone: (() -> Unit)? = null, onChange: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        textStyle = (if (mono) CatalogueStyle else MaterialTheme.typography.bodyLarge).copy(color = colors.onBackground),
        keyboardOptions = KeyboardOptions(imeAction = if (onDone != null) ImeAction.Search else ImeAction.Next),
        keyboardActions = KeyboardActions(onSearch = { onDone?.invoke() }),
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Every word must appear somewhere in the pressing's details ("uk 1997", "cdp 7"). */
internal fun matchesFilter(m: ScanMatchEntity, filter: String): Boolean {
    val words = filter.lowercase().split(' ').filter { it.isNotBlank() }
    if (words.isEmpty()) return true
    val hay = listOf(m.title, m.artist, m.label, m.catno, m.country, m.year.toString(), m.format).joinToString(" ").lowercase()
    return words.all { it in hay }
}

private fun plural(n: Int, word: String) = if (n == 1) word else if (word.endsWith("ch")) word + "es" else word + "s"
