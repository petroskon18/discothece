package app.crate.scanner.ui.settings

import app.crate.scanner.data.scan.SCANNER_TEST_FOLDER
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crate.scanner.data.auth.AuthState
import app.crate.scanner.data.auth.CredentialSource
import app.crate.scanner.data.settings.Appearance
import app.crate.scanner.data.sync.PullProgress
import app.crate.scanner.data.sync.SyncState
import app.crate.scanner.ui.common.syncedAgo
import app.crate.scanner.ui.library.BrassLabel
import app.crate.scanner.ui.theme.CatalogueStyle
import app.crate.scanner.ui.theme.LocalShelfColors
import java.text.NumberFormat

@Composable
fun SettingsScreen(onBack: () -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val auth by vm.authState.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    val stats by vm.stats.collectAsStateWithLifecycle()
    val sync by vm.sync.collectAsStateWithLifecycle()
    val rate by vm.rate.collectAsStateWithLifecycle()
    val token by vm.token.collectAsStateWithLifecycle()
    val creating by vm.creatingFolder.collectAsStateWithLifecycle()
    val appearance by vm.appearance.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val shelf = LocalShelfColors.current
    val n = NumberFormat.getIntegerInstance()

    Column(
        Modifier.fillMaxSize().background(colors.background).safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
    ) {
        TextButton(onClick = onBack, modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp)) { Text("Back") }
        Text("Settings", style = MaterialTheme.typography.headlineLarge, color = colors.onBackground)

        // --- Account ---
        SectionTitle("Discogs account")
        when (val a = auth) {
            AuthState.Loading -> Muted("Checking your Discogs account…")
            AuthState.SignedOut -> Muted("Not connected. Add a personal access token below.")
            AuthState.Rejected -> Muted("Discogs didn't accept the token. It may have been revoked.")
            is AuthState.Unreachable -> {
                Muted("Can't reach Discogs right now.")
                TextButton(onClick = vm::retry, modifier = Modifier.heightIn(min = 48.dp)) { Text("Try again") }
            }
            is AuthState.SignedIn -> {
                Text(
                    buildAnnotatedString {
                        append("Signed in as ")
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(a.username) }
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onBackground,
                )
                Text(
                    when (a.source) {
                        CredentialSource.Saved -> "personal token · saved on this phone"
                        CredentialSource.DebugBuild -> "personal token · from debug build"
                    },
                    style = CatalogueStyle,
                    color = colors.onSurfaceVariant,
                )
            }
        }

        // --- Library sync ---
        SectionTitle("Library")
        stats?.takeIf { it.lastFullSyncAt != null }?.let { s ->
            Text(
                "${n.format(s.copies)} ${if (s.copies == 1) "copy" else "copies"} · wantlist ${n.format(s.wants)} · synced ${syncedAgo(s.lastFullSyncAt!!)}",
                style = CatalogueStyle,
                color = colors.onSurfaceVariant,
            )
        }
        when (val sy = sync) {
            is SyncState.Running -> Muted(
                when (sy.progress.stage) {
                    PullProgress.Stage.Folders -> "Reading folders and fields…"
                    PullProgress.Stage.Collection -> "Reading your collection · ${n.format(sy.progress.done)} of ${sy.progress.total?.let(n::format) ?: "…"}"
                    PullProgress.Stage.Wantlist -> "Reading your wantlist · ${n.format(sy.progress.done)} of ${sy.progress.total?.let(n::format) ?: "…"}"
                },
            )
            is SyncState.Failed -> Muted(if (sy.offline) "Couldn't reach Discogs. Your library here is unchanged." else "Discogs returned an error. Your library here is unchanged.")
            is SyncState.Done -> with(sy.summary) {
                if (added + removed + changed > 0) Muted(
                    listOfNotNull(
                        added.takeIf { it > 0 }?.let { "$it new" },
                        changed.takeIf { it > 0 }?.let { "$it changed" },
                        removed.takeIf { it > 0 }?.let { "$it removed" },
                    ).joinToString(" · ") + " since last sync.",
                )
            }
            SyncState.Idle -> Unit
        }
        TextButton(onClick = vm::rebuild, enabled = sync !is SyncState.Running && auth is AuthState.SignedIn, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Rebuild library from Discogs")
        }

        // --- Folders ---
        if (folders.isNotEmpty()) {
            SectionTitle("Folders")
            folders.forEach { f ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (f.name == SCANNER_TEST_FOLDER) BrassLabel(f.name)
                    else Text(f.name, style = MaterialTheme.typography.bodyLarge, color = colors.onBackground)
                    Spacer(Modifier.weight(1f))
                    Text(f.count.toString(), style = CatalogueStyle, color = colors.onSurfaceVariant)
                }
                HorizontalDivider(color = shelf.rule)
            }
            Spacer(Modifier.height(12.dp))
            if (folders.none { it.name == SCANNER_TEST_FOLDER }) {
                Muted("New records go into a folder called “$SCANNER_TEST_FOLDER” until you choose otherwise. It doesn't exist yet.")
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = vm::createScannerTestFolder, enabled = !creating, shape = MaterialTheme.shapes.small, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(if (creating) "Creating…" else "Create “$SCANNER_TEST_FOLDER” folder")
                }
            } else {
                Muted("New records go into “$SCANNER_TEST_FOLDER” for now.")
            }
        }

        // --- Token ---
        SectionTitle("Personal access token")
        Muted("Generate one on discogs.com under Settings → Developers. It's checked with Discogs, then stored encrypted on this phone.")
        Spacer(Modifier.height(12.dp))
        var tokenText by rememberSaveable { mutableStateOf("") }
        OutlinedTextField(
            value = tokenText,
            onValueChange = { tokenText = it },
            label = { Text("Personal access token") },
            singleLine = true,
            shape = MaterialTheme.shapes.small,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = { vm.saveToken(tokenText); tokenText = "" },
                enabled = tokenText.isNotBlank() && !token.checking,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(if (token.checking) "Checking…" else "Save and check") }
            if ((auth as? AuthState.SignedIn)?.source == CredentialSource.Saved) {
                TextButton(onClick = vm::signOut, modifier = Modifier.heightIn(min = 48.dp)) { Text("Remove saved token") }
            }
        }
        token.message?.let { Spacer(Modifier.height(8.dp)); Muted(it) }

        // --- Appearance ---
        SectionTitle("Appearance")
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Appearance.entries.forEach { a ->
                val selected = a == appearance
                Column(Modifier.heightIn(min = 48.dp).clickable(role = Role.RadioButton) { vm.setAppearance(a) }, verticalArrangement = Arrangement.Center) {
                    Text(
                        when (a) { Appearance.System -> "Match phone"; Appearance.Light -> "Light"; Appearance.Dark -> "Dark" },
                        style = MaterialTheme.typography.titleMedium,
                        color = if (selected) colors.onBackground else colors.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(Modifier.width(24.dp).height(2.dp).background(if (selected) colors.primary else Color.Transparent))
                }
            }
        }

        Spacer(Modifier.height(32.dp))
        Text(
            when {
                rate.backingOff -> "API · paused, rate limit"
                rate.remaining != null && rate.limit != null -> "API · ${rate.remaining}/${rate.limit} left this minute"
                else -> "API · idle"
            },
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SectionTitle(text: String) {
    Spacer(Modifier.height(32.dp))
    Text(text, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun Muted(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
