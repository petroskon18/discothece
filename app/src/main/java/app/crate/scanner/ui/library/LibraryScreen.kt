package app.crate.scanner.ui.library

import app.crate.scanner.ui.common.DiscothecaSignature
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crate.scanner.data.sync.PullProgress
import app.crate.scanner.data.auth.AuthState
import app.crate.scanner.data.sync.SyncState
import app.crate.scanner.ui.common.syncedAgo
import app.crate.scanner.ui.theme.CatalogueStyle
import java.text.NumberFormat

@Composable
fun LibraryScreen(
    onOpen: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onScan: () -> Unit,
    onOpenCrate: () -> Unit,
    vm: LibraryViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val crateCount by vm.crateCount.collectAsStateWithLifecycle()
    val outboxCounts by vm.outboxCounts.collectAsStateWithLifecycle()
    val notices by vm.notices.collectAsStateWithLifecycle()
    val auth by vm.auth.collectAsStateWithLifecycle()
    var filtersOpen by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme

    Column(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding()) {
        Header(ui, auth, onOpenSettings)
        ScopeAndView(ui, vm::setScope, vm::setView)
        SearchField(ui.query.text, vm::setText)
        Controls(ui, vm::setSort, onOpenFilters = { filtersOpen = true }, onClear = vm::clearFilters)
        SyncStrip(outboxCounts, notices, vm::dismissNotice)

        PullToRefreshBox(
            isRefreshing = ui.sync is SyncState.Running,
            onRefresh = vm::refresh,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            when {
                !ui.loaded -> Unit
                ui.totalInScope == 0 && (auth is AuthState.SignedOut || auth is AuthState.Rejected) ->
                    SignInState(rejected = auth is AuthState.Rejected, onOpenSettings = onOpenSettings)
                ui.totalInScope == 0 && ui.sync is SyncState.Running -> FirstPull()
                ui.totalInScope == 0 -> EmptyState(ui.scope)
                ui.shown == 0 -> NoMatches(onClear = { vm.clearFilters(); vm.setText("") })
                ui.view == ViewMode.Shelf -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 40.dp)) {
                    items(ui.shelves, key = { it.key }) { g ->
                        Column(Modifier.padding(bottom = 28.dp)) {
                            Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                                BrassLabel(g.title)
                                Spacer(Modifier.width(10.dp))
                                Text(g.entries.size.toString(), style = CatalogueStyle, color = colors.onSurfaceVariant)
                            }
                            Spacer(Modifier.height(12.dp))
                            ShelfRow(g.entries, onOpen, vm::ensureColor)
                        }
                    }
                }
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(104.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 40.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    ui.shelves.forEach { g ->
                        if (ui.shelves.size > 1) {
                            item(key = "h" + g.key, span = { GridItemSpan(maxLineSpan) }) {
                                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    BrassLabel(g.title)
                                    Spacer(Modifier.width(10.dp))
                                    Text(g.entries.size.toString(), style = CatalogueStyle, color = colors.onSurfaceVariant)
                                }
                            }
                        }
                        items(g.entries, key = { it.key }) { CoverTile(it, onOpen, vm::ensureColor) }
                    }
                }
            }
        }

        ScanBar(crateCount, onScan, onOpenCrate)
    }

    if (filtersOpen) FilterSheet(ui, vm, onDismiss = { filtersOpen = false })
}

/** Edits not yet confirmed by Discogs, and notices about changes that had to be dropped (brief 5.4). */
@Composable
private fun SyncStrip(counts: app.crate.scanner.data.local.OutboxCounts, notices: List<app.crate.scanner.data.local.NoticeEntity>, onDismiss: (Long) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(horizontal = 24.dp)) {
        notices.take(3).forEach { n ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(n.text, style = MaterialTheme.typography.bodyMedium, color = colors.error, modifier = Modifier.weight(1f))
                TextButton(onClick = { onDismiss(n.id) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("OK") }
            }
        }
        val parts = listOfNotNull(
            counts.pending.takeIf { it > 0 }?.let { "$it ${if (it == 1) "change" else "changes"} waiting to sync" },
            counts.failed.takeIf { it > 0 }?.let { "$it refused by Discogs" },
        )
        if (parts.isNotEmpty()) {
            Text(parts.joinToString(" · "), style = CatalogueStyle, color = colors.primary, modifier = Modifier.padding(vertical = 6.dp))
        }
    }
}

@Composable
private fun ScanBar(crateCount: Int, onScan: () -> Unit, onOpenCrate: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column {
        androidx.compose.material3.HorizontalDivider(color = colors.outlineVariant)
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (crateCount > 0) {
                TextButton(onClick = onOpenCrate, modifier = Modifier.heightIn(min = 48.dp)) { Text("Crate · $crateCount") }
            }
            Spacer(Modifier.weight(1f))
            androidx.compose.material3.Button(onClick = onScan, shape = MaterialTheme.shapes.small, modifier = Modifier.heightIn(min = 52.dp)) {
                Text("Scan records")
            }
        }
    }
}

@Composable
private fun Header(ui: LibraryUi, auth: AuthState, onOpenSettings: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val n = NumberFormat.getIntegerInstance()
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Library", style = MaterialTheme.typography.headlineLarge, color = colors.onBackground, modifier = Modifier.weight(1f))
        TextButton(onClick = onOpenSettings, modifier = Modifier.heightIn(min = 48.dp)) { Text("Settings") }
    }
    val sync = ui.sync
    Text(
        when {
            sync is SyncState.Running && sync.progress.stage == PullProgress.Stage.Collection ->
                "Reading your collection · ${n.format(sync.progress.done)} of ${sync.progress.total?.let(n::format) ?: "…"}"
            sync is SyncState.Running -> "Syncing with Discogs…"
            auth is AuthState.Rejected -> "Discogs sign-in expired · sign in again in Settings"
            sync is SyncState.Failed && sync.offline -> "Offline · showing what's on this phone"
            sync is SyncState.Failed -> "Discogs had a problem · showing what's on this phone"
            ui.stats?.lastFullSyncAt != null -> "synced ${syncedAgo(ui.stats.lastFullSyncAt)}"
            else -> " "
        },
        style = CatalogueStyle,
        color = colors.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 24.dp),
    )
}

@Composable
private fun ScopeAndView(ui: LibraryUi, onScope: (Scope) -> Unit, onView: (ViewMode) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tab("Collection  ${ui.collectionCount}", ui.scope == Scope.Collection) { onScope(Scope.Collection) }
        Spacer(Modifier.width(20.dp))
        Tab("Wantlist  ${ui.wantCount}", ui.scope == Scope.Wantlist) { onScope(Scope.Wantlist) }
        Spacer(Modifier.weight(1f))
        Tab("Shelf", ui.view == ViewMode.Shelf, small = true) { onView(ViewMode.Shelf) }
        Spacer(Modifier.width(14.dp))
        Tab("Covers", ui.view == ViewMode.Covers, small = true) { onView(ViewMode.Covers) }
    }
}

@Composable
private fun Tab(label: String, selected: Boolean, small: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.heightIn(min = 48.dp).clickable(role = Role.Tab, onClick = onClick),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            label,
            style = if (small) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleMedium,
            color = if (selected) colors.onBackground else colors.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Box(Modifier.width(20.dp).height(2.dp).background(if (selected) colors.primary else Color.Transparent))
    }
}

@Composable
private fun SearchField(text: String, onText: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    OutlinedTextField(
        value = text,
        onValueChange = onText,
        placeholder = { Text("Artist, title, label, cat no") },
        singleLine = true,
        shape = MaterialTheme.shapes.small,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        trailingIcon = if (text.isNotEmpty()) {
            { TextButton(onClick = { onText("") }) { Text("Clear") } }
        } else null,
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedBorderColor = colors.outline,
            focusedBorderColor = colors.onSurfaceVariant,
        ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 8.dp),
    )
}

@Composable
private fun Controls(ui: LibraryUi, onSort: (SortKey) -> Unit, onOpenFilters: () -> Unit, onClear: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var sortOpen by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box {
            TextButton(onClick = { sortOpen = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Sort: ${ui.query.sort.label}")
            }
            DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                SortKey.entries.forEach { k ->
                    DropdownMenuItem(
                        text = { Text(k.label, color = if (k == ui.query.sort) colors.primary else colors.onSurface) },
                        onClick = { onSort(k); sortOpen = false },
                    )
                }
            }
        }
        TextButton(onClick = onOpenFilters, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(if (ui.query.filterCount > 0) "Filter · ${ui.query.filterCount}" else "Filter")
        }
        if (ui.query.filterCount > 0) {
            TextButton(onClick = onClear, modifier = Modifier.heightIn(min = 48.dp)) { Text("Clear") }
        }
        Spacer(Modifier.weight(1f))
        if (ui.shown != ui.totalInScope) {
            Text("${ui.shown} of ${ui.totalInScope}", style = CatalogueStyle, color = colors.onSurfaceVariant, modifier = Modifier.padding(end = 12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterSheet(ui: LibraryUi, vm: LibraryViewModel, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.background,
        shape = MaterialTheme.shapes.large,
    ) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            Text("Filter", style = MaterialTheme.typography.headlineMedium, color = colors.onBackground)
            if (ui.scope == Scope.Collection && ui.folders.isNotEmpty()) {
                FilterSection("Folder") {
                    val counts = ui.facets.folders.toMap()
                    ui.folders.forEach { f ->
                        Chip("${f.name}  ${counts[f.id] ?: 0}", ui.query.folderId == f.id) {
                            vm.setFolder(if (ui.query.folderId == f.id) null else f.id)
                        }
                    }
                }
            }
            if (ui.facets.formats.isNotEmpty()) {
                FilterSection("Format") {
                    ui.facets.formats.forEach { (name, count) ->
                        Chip("$name  $count", ui.query.format == name) { vm.setFormat(if (ui.query.format == name) null else name) }
                    }
                }
            }
            if (ui.facets.decades.isNotEmpty()) {
                FilterSection("Decade") {
                    ui.facets.decades.forEach { (d, count) ->
                        Chip("${d}s  $count", ui.query.decade == d) { vm.setDecade(if (ui.query.decade == d) null else d) }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row {
                TextButton(onClick = vm::clearFilters, enabled = ui.query.filterCount > 0, modifier = Modifier.heightIn(min = 48.dp)) { Text("Clear filters") }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Show ${ui.shown}") }
            }
        }
    }
}

@Composable
private fun FilterSection(title: String, content: @Composable () -> Unit) {
    Spacer(Modifier.height(20.dp))
    Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        shape = MaterialTheme.shapes.small,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = colors.primary,
            selectedLabelColor = colors.onPrimary,
        ),
        modifier = Modifier.heightIn(min = 48.dp),
    )
}

@Composable
private fun EmptyState(scope: Scope) {
    // Inside PullToRefreshBox: needs to be scrollable for the pull gesture to work.
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp)) {
        item {
            Text(
                if (scope == Scope.Collection) "No records yet" else "Nothing on your wantlist",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (scope == Scope.Collection) "Your Discogs collection is empty. Scanned records will stand here, one shelf per folder."
                else "Releases you want on Discogs will show up here.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** No library yet because nobody is signed in (fresh install, or the sign-in was revoked). */
@Composable
private fun SignInState(rejected: Boolean, onOpenSettings: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp)) {
        item {
            if (!rejected) {
                DiscothecaSignature(
                    markHeight = 40.dp,
                    nameStyle = MaterialTheme.typography.headlineMedium,
                )
                Spacer(Modifier.height(32.dp))
            }
            Text(
                if (rejected) "Sign in again" else "Connect your Discogs account",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (rejected) "Discogs no longer accepts this phone's sign-in. It may have been revoked on discogs.com."
                else "Your library here is a copy of your Discogs collection. Sign in to bring it in; scanning works once you're connected.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            androidx.compose.material3.Button(onClick = onOpenSettings, shape = MaterialTheme.shapes.small, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Go to sign-in")
            }
        }
    }
}

/** The very first pull: say what's happening rather than "no records". */
@Composable
private fun FirstPull() {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp)) {
        item {
            Text("Bringing in your collection", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
            Spacer(Modifier.height(8.dp))
            Text(
                "Reading every record from Discogs, 100 at a time. Large collections take a few minutes; you can leave this screen.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun NoMatches(onClear: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp)) {
        item {
            Text("Nothing matches", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = onClear, modifier = Modifier.heightIn(min = 48.dp)) { Text("Clear search and filters") }
        }
    }
}
