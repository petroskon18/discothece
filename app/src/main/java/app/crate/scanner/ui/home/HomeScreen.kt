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
import app.crate.scanner.data.remote.FolderDto
import app.crate.scanner.ui.theme.CatalogueStyle
import app.crate.scanner.ui.theme.LocalShelfColors

@Composable
fun HomeScreen(onOpenSettings: () -> Unit, vm: HomeViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    HomeContent(ui, onOpenSettings, vm::retry, vm::createScannerTestFolder)
}

@Composable
private fun HomeContent(ui: HomeUi, onOpenSettings: () -> Unit, onRetry: () -> Unit, onCreateFolder: () -> Unit) {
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
                Text("Folders", style = MaterialTheme.typography.titleLarge, color = colors.onBackground)
                Spacer(Modifier.height(12.dp))
                when (val f = ui.folders) {
                    FoldersState.Idle, FoldersState.Loading -> Muted("Reading your folders…")
                    FoldersState.Failed -> Muted("Couldn't read your folders. Check the connection and try again.")
                    is FoldersState.Loaded -> {
                        f.folders.forEach { FolderRow(it, isTest = it.name == SCANNER_TEST_FOLDER) }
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
private fun FolderRow(folder: FolderDto, isTest: Boolean) {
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
