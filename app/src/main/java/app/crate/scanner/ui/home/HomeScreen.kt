package app.crate.scanner.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crate.scanner.data.auth.AuthState
import app.crate.scanner.data.auth.CredentialSource
import app.crate.scanner.data.local.FolderEntity
import app.crate.scanner.data.local.LibraryStats
import app.crate.scanner.data.sync.PullProgress
import app.crate.scanner.data.sync.SyncState
import android.text.format.DateUtils
import java.text.NumberFormat
import app.crate.scanner.ui.theme.CatalogueStyle
import app.crate.scanner.ui.theme.LocalShelfColors

@Composable
fun HomeScreen(onOpenSettings: () -> Unit, onOpenShelf: () -> Unit, vm: HomeViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    HomeContent(ui, onOpenSettings, onOpenShelf, vm::retry, vm::createScannerTestFolder, vm::rebuild)
}

@Composable
private fun HomeContent(
    ui: HomeUi,
    onOpenSettings: () -> Unit,
    onOpenShelf: () -> Unit,
    onRetry: () -> Unit,
    onCreateFolder: () -> Unit,
    onRebuild: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxSize().background(colors.background).safeDrawingPadding().padding(horizontal = 24.dp),
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 40.dp, bottom = 96.dp)) {
            Text("Crate", style = MaterialTheme.typography.displayLarge, color = colors.onBackground)
            Spacer(Modifier.height(20.dp))
            AuthBlock(ui.auth, onOpenSettings, onRetry)

            if (ui.auth is AuthState.SignedIn) {
                Spacer(Modifier.height(36.dp))
                LibraryBlock(ui.stats, ui.sync, onRebuild)
                OutlinedButton(onClick = onOpenShelf, shape = MaterialTheme.shapes.small, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Open shelf preview")
                }

                Spacer(Modifier.height(36.dp))
                Text("Folders", style = MaterialTheme.typography.titleLarge, color = colors.onBackground)
                Spacer(Modifier.height(12.dp))
                if (ui.folders.isEmpty()) {
                    Muted(if (ui.sync is SyncState.Running) "Reading your folders…" else "No folders yet.")
                } else {
                    ui.folders.forEach { FolderRow(it, isTest = it.name == SCANNER_TEST_FOLDER) }
                    Spacer(Modifier.height(20.dp))
                    if (ui.scannerTest == null) {
                        Muted("New records go into a folder called “$SCANNER_TEST_FOLDER” until you choose otherwise. It doesn't exist yet.")
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(onClick = onCreateFolder, enabled = !ui.creatingFolder, shape = MaterialTheme.shapes.small, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(if (ui.creatingFolder) "Creating…" else "Create “$SCANNER_TEST_FOLDER” folder")
                        }
                    } else {
                        Muted("New records go into “$SCANNER_TEST_FOLDER” for now.")
                    }
                }
            }
        }

        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val r = ui.rate
            Text(
                when {
                    r.backingOff -> "API · paused, rate limit"
                    r.remaining != null && r.limit != null -> "API · ${r.remaining}/${r.limit} left this minute"
                    else -> "API · idle"
                },
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
            TextButton(onClick = onOpenSettings, modifier = Modifier.heightIn(min = 48.dp)) { Text("Settings") }
        }
    }
}

@Composable
private fun AuthBlock(state: AuthState, onOpenSettings: () -> Unit, onRetry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    when (state) {
        AuthState.Loading -> Muted("Checking your Discogs account…")
        AuthState.SignedOut -> {
            Muted("Not connected to Discogs yet. Add your personal access token in Settings.")
            TextButton(onClick = onOpenSettings) { Text("Open Settings") }
        }
        AuthState.Rejected -> {
            Muted("Discogs didn't accept the token. It may have been revoked.")
            TextButton(onClick = onOpenSettings) { Text("Replace token") }
        }
        is AuthState.Unreachable -> {
            Muted("Can't reach Discogs right now.")
            TextButton(onClick = onRetry) { Text("Try again") }
        }
        is AuthState.SignedIn -> {
            Text(
                buildAnnotatedString {
                    append("Signed in as ")
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(state.username) }
                },
                style = MaterialTheme.typography.headlineMedium,
                color = colors.onBackground,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                when (state.source) {
                    CredentialSource.Saved -> "personal token · saved on this phone"
                    CredentialSource.DebugBuild -> "personal token · from debug build"
                },
                style = CatalogueStyle,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FolderRow(folder: FolderEntity, isTest: Boolean) {
    val shelf = LocalShelfColors.current
    val colors = MaterialTheme.colorScheme
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (isTest) {
                Box(Modifier.background(shelf.brass, MaterialTheme.shapes.extraSmall).padding(horizontal = 8.dp, vertical = 3.dp)) {
                    Text(folder.name.uppercase(), style = MaterialTheme.typography.labelMedium, color = shelf.onBrass)
                }
            } else {
                Text(folder.name, style = MaterialTheme.typography.bodyLarge, color = colors.onBackground)
            }
            Text(folder.count.toString(), style = CatalogueStyle, color = colors.onSurfaceVariant)
        }
        HorizontalDivider(color = shelf.rule)
    }
}

@Composable
private fun Muted(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun LibraryBlock(stats: LibraryStats?, sync: SyncState, onRebuild: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val n = NumberFormat.getIntegerInstance()
    Text("Library", style = MaterialTheme.typography.titleLarge, color = colors.onBackground)
    Spacer(Modifier.height(8.dp))
    if (stats != null && stats.lastFullSyncAt != null) {
        val copies = stats.copies
        Text(
            when {
                copies == 0 -> "Your collection is empty on Discogs."
                copies == stats.releases -> "${n.format(copies)} ${if (copies == 1) "record" else "records"} on this phone"
                else -> "${n.format(copies)} copies of ${n.format(stats.releases)} releases on this phone"
            },
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onBackground,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "wantlist ${n.format(stats.wants)} · synced ${syncedAgo(stats.lastFullSyncAt)}",
            style = CatalogueStyle,
            color = colors.onSurfaceVariant,
        )
    }
    Spacer(Modifier.height(10.dp))
    when (sync) {
        is SyncState.Running -> {
            val p = sync.progress
            Muted(
                when (p.stage) {
                    PullProgress.Stage.Folders -> "Reading folders and fields…"
                    PullProgress.Stage.Collection -> "Reading your collection · ${n.format(p.done)} of ${p.total?.let(n::format) ?: "…"}"
                    PullProgress.Stage.Wantlist -> "Reading your wantlist · ${n.format(p.done)} of ${p.total?.let(n::format) ?: "…"}"
                },
            )
        }
        is SyncState.Failed -> Muted(
            if (sync.offline) "Couldn't reach Discogs. Your library here is unchanged."
            else "Discogs returned an error. Your library here is unchanged.",
        )
        is SyncState.Done -> {
            val s = sync.summary
            if (s.added + s.removed + s.changed > 0) {
                Muted(listOfNotNull(
                    s.added.takeIf { it > 0 }?.let { "$it new" },
                    s.changed.takeIf { it > 0 }?.let { "$it changed" },
                    s.removed.takeIf { it > 0 }?.let { "$it removed" },
                ).joinToString(" · ") + " since last sync.")
            }
        }
        SyncState.Idle -> Unit
    }
    TextButton(onClick = onRebuild, enabled = sync !is SyncState.Running, modifier = Modifier.heightIn(min = 48.dp)) {
        Text("Rebuild library from Discogs")
    }
}

private fun syncedAgo(at: Long): String {
    val now = System.currentTimeMillis()
    return if (now - at < DateUtils.MINUTE_IN_MILLIS) "just now"
    else DateUtils.getRelativeTimeSpanString(at, now, DateUtils.MINUTE_IN_MILLIS).toString().lowercase()
}
