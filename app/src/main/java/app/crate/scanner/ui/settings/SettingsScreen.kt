package app.crate.scanner.ui.settings

import app.crate.scanner.ui.common.DiscothecaSignature
import app.crate.scanner.BuildConfig
import app.crate.scanner.data.auth.KeySource
import androidx.compose.foundation.layout.offset
import app.crate.scanner.ui.theme.FlushButtonPadding
import app.crate.scanner.data.scan.SCANNER_TEST_FOLDER
import androidx.compose.foundation.background
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import app.crate.scanner.data.auth.SignInState
import kotlinx.coroutines.launch
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Switch
import androidx.compose.runtime.remember
import androidx.compose.ui.text.input.KeyboardCapitalization
import app.crate.scanner.data.local.FolderEntity
import app.crate.scanner.data.outbox.isTestFolder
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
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
    val outboxCounts by vm.outboxCounts.collectAsStateWithLifecycle()
    val appKey by vm.appKey.collectAsStateWithLifecycle()
    val appKeyUi by vm.appKeyUi.collectAsStateWithLifecycle()
    val testOnly by vm.testOnly.collectAsStateWithLifecycle()
    val folderMessage by vm.folderMessage.collectAsStateWithLifecycle()
    val folderBusy by vm.folderBusy.collectAsStateWithLifecycle()
    val signIn by vm.signIn.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val uiScope = rememberCoroutineScope()
    val browserColor = MaterialTheme.colorScheme.background.toArgb()
    val startSignIn: () -> Unit = {
        uiScope.launch {
            vm.beginSignIn()?.let { url ->
                CustomTabsIntent.Builder()
                    .setDefaultColorSchemeParams(CustomTabColorSchemeParams.Builder().setToolbarColor(browserColor).build())
                    .setShowTitle(true)
                    .build()
                    .launchUrl(context, url.toUri())
            }
        }
    }
    val colors = MaterialTheme.colorScheme
    val shelf = LocalShelfColors.current
    val n = NumberFormat.getIntegerInstance()

    Column(
        Modifier.fillMaxSize().background(colors.background).safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
    ) {
        TextButton(onClick = onBack, modifier = Modifier.offset(x = (-12).dp).padding(top = 8.dp).heightIn(min = 48.dp)) { Text("Back") }
        Text("Settings", style = MaterialTheme.typography.headlineLarge, color = colors.onBackground)

        // --- Account ---
        SectionTitle("Discogs account")
        when (val a = auth) {
            AuthState.Loading -> Muted("Checking your Discogs account…")
            AuthState.SignedOut -> Muted("Not connected to Discogs yet.")
            AuthState.Rejected -> Muted("Discogs didn't accept the token. It may have been revoked.")
            is AuthState.Unreachable -> {
                Muted("Can't reach Discogs right now.")
                TextButton(onClick = vm::retry, modifier = Modifier.heightIn(min = 48.dp), contentPadding = FlushButtonPadding) { Text("Try again") }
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
                        CredentialSource.OAuth -> "signed in with Discogs · saved on this phone"
                        CredentialSource.Saved -> "personal token · saved on this phone"
                        CredentialSource.DebugBuild -> "personal token · from debug build"
                    },
                    style = CatalogueStyle,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        val signedInWithOAuth = (auth as? AuthState.SignedIn)?.source == CredentialSource.OAuth
        when (val si = signIn) {
            SignInState.Starting -> Muted("Asking Discogs for a sign-in page…")
            SignInState.InBrowser -> {
                Muted("Approve the app on the Discogs page in the browser. You'll come back here.")
                TextButton(onClick = vm::cancelSignIn, modifier = Modifier.heightIn(min = 48.dp), contentPadding = FlushButtonPadding) { Text("Cancel") }
            }
            SignInState.Finishing -> Muted("Finishing sign-in…")
            is SignInState.Failed -> Muted(si.message)
            SignInState.Idle -> Unit
        }
        if (!signedInWithOAuth && appKey != null && signIn !is SignInState.Finishing) {
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = startSignIn,
                enabled = signIn !is SignInState.Starting,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("Sign in with Discogs") }
            Spacer(Modifier.height(4.dp))
            Text(
                "Opens discogs.com in the browser. You type your password there, never in this app.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
        AppKeySection(appKey, appKeyUi, signedInWithOAuth, vm::saveAppKey, vm::removeAppKey)
        if (signedInWithOAuth) {
            TextButton(onClick = vm::signOut, modifier = Modifier.heightIn(min = 48.dp), contentPadding = FlushButtonPadding) { Text("Sign out") }
            Text(
                "To cut the app off completely, also revoke it on discogs.com under Settings → Applications.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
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
        TextButton(onClick = vm::rebuild, enabled = sync !is SyncState.Running && auth is AuthState.SignedIn, modifier = Modifier.heightIn(min = 48.dp), contentPadding = FlushButtonPadding) {
            Text("Rebuild library from Discogs")
        }
        if (outboxCounts.pending > 0) Muted("${outboxCounts.pending} ${if (outboxCounts.pending == 1) "change" else "changes"} waiting to sync. They're sent when there's a connection.")
        if (outboxCounts.failed > 0) {
            Muted("${outboxCounts.failed} ${if (outboxCounts.failed == 1) "change was" else "changes were"} refused by Discogs. Open the record to see why.")
            TextButton(onClick = vm::retrySync, modifier = Modifier.heightIn(min = 48.dp), contentPadding = FlushButtonPadding) { Text("Try them again") }
        }

        // --- Folders ---
        if (folders.isNotEmpty()) {
            SectionTitle("Folders")
            folders.forEach { f ->
                FolderRow(f, editable = f.id != 0L && f.id != 1L, busy = folderBusy, onRename = { vm.renameFolder(f.id, it) }, onDelete = { vm.deleteFolder(f.id) })
                HorizontalDivider(color = shelf.rule)
            }
            Spacer(Modifier.height(4.dp))
            var naming by rememberSaveable { mutableStateOf(false) }
            TextButton(onClick = { naming = true }, enabled = !folderBusy && auth is AuthState.SignedIn, modifier = Modifier.heightIn(min = 48.dp), contentPadding = FlushButtonPadding) {
                Text(if (folderBusy) "Working…" else "New folder")
            }
            if (naming) NameDialog("New folder", if (testOnly) "$SCANNER_TEST_FOLDER " else "", onDismiss = { naming = false }) { naming = false; vm.createFolder(it) }
            folderMessage?.let { Muted(it) }
            Spacer(Modifier.height(8.dp))
            if (folders.none { it.name == SCANNER_TEST_FOLDER }) {
                Muted("New records go into a folder called “$SCANNER_TEST_FOLDER” until you choose otherwise. It doesn't exist yet.")
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = vm::createScannerTestFolder, enabled = !creating, shape = MaterialTheme.shapes.small, modifier = Modifier.heightIn(min = 48.dp), contentPadding = FlushButtonPadding) {
                    Text(if (creating) "Creating…" else "Create “$SCANNER_TEST_FOLDER” folder")
                }
            } else {
                Muted("New records go into “$SCANNER_TEST_FOLDER” for now.")
            }
        }

        // --- Test mode (brief 0.5) ---
        SectionTitle("Test mode")
        var confirmOff by rememberSaveable { mutableStateOf(false) }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .toggleable(value = testOnly, role = Role.Switch) { on -> if (on) vm.setTestOnly(true) else confirmOff = true },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Only change “$SCANNER_TEST_FOLDER” folders", style = MaterialTheme.typography.bodyLarge, color = colors.onBackground)
                Text(
                    if (testOnly) "Edits, moves, removals and folder changes are limited to folders named “$SCANNER_TEST_FOLDER…”. The rest of your collection is read-only here."
                    else "Off: edits can reach every folder in your Discogs collection.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(16.dp))
            Switch(checked = testOnly, onCheckedChange = null)
        }
        if (confirmOff) {
            AlertDialog(
                onDismissRequest = { confirmOff = false },
                title = { Text("Turn off test mode?") },
                text = { Text("The app will then be able to move, edit and remove any record in your real Discogs collection, and rename or delete any folder.") },
                confirmButton = { TextButton(onClick = { confirmOff = false; vm.setTestOnly(false) }) { Text("Turn off") } },
                dismissButton = { TextButton(onClick = { confirmOff = false }) { Text("Keep it on") } },
            )
        }

        // --- Token ---
        SectionTitle("Personal access token")
        Muted("For development, instead of signing in. Generate one on discogs.com under Settings → Developers. It's checked with Discogs, then stored encrypted on this phone.")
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
                TextButton(onClick = vm::signOut, modifier = Modifier.heightIn(min = 48.dp), contentPadding = FlushButtonPadding) { Text("Remove saved token") }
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
        Spacer(Modifier.height(40.dp))
        DiscothecaSignature(markHeight = 28.dp, nameStyle = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Muted("Version ${BuildConfig.VERSION_NAME}")
        Spacer(Modifier.height(24.dp))
    }
}

/** A folder; tap it for Rename / Delete (Discogs' own "All" and "Uncategorized" can't be changed). */
@Composable
private fun FolderRow(f: FolderEntity, editable: Boolean, busy: Boolean, onRename: (String) -> Unit, onDelete: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .then(if (editable && !busy) Modifier.clickable(onClickLabel = "Rename or delete") { menu = true } else Modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isTestFolder(f.name)) BrassLabel(f.name)
            else Text(f.name, style = MaterialTheme.typography.bodyLarge, color = colors.onBackground)
            Spacer(Modifier.weight(1f))
            Text(f.count.toString(), style = CatalogueStyle, color = colors.onSurfaceVariant)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renaming = true })
            DropdownMenuItem(text = { Text("Delete") }, enabled = f.count == 0, onClick = { menu = false; deleting = true })
            if (f.count > 0) {
                Text("Only empty folders can be deleted", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
            }
        }
    }
    if (renaming) NameDialog("Rename folder", f.name, onDismiss = { renaming = false }) { renaming = false; onRename(it) }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("Delete “${f.name}”?") },
            text = { Text("The folder is empty. It will be deleted on Discogs.") },
            confirmButton = { TextButton(onClick = { deleting = false; onDelete() }) { Text("Delete", color = colors.error) } },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    // Cursor at the end of the existing text, field focused, so typing continues it.
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text("Folder name") },
                shape = MaterialTheme.shapes.small,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(text.text) }, enabled = text.text.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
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

/**
 * "Bring your own key": release builds carry no Discogs app secret, so the user registers their
 * own Discogs application and pastes its key here. Hidden when a debug build brings its own.
 */
@Composable
private fun AppKeySection(
    source: KeySource?,
    ui: TokenUi,
    signedInWithOAuth: Boolean,
    onSave: (String, String) -> Unit,
    onRemove: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    when (source) {
        KeySource.Build -> return
        KeySource.Phone -> {
            var confirm by remember { mutableStateOf(false) }
            Spacer(Modifier.height(16.dp))
            Text("your Discogs app key · saved on this phone", style = CatalogueStyle, color = colors.onSurfaceVariant)
            TextButton(
                onClick = { if (signedInWithOAuth) confirm = true else onRemove() },
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = FlushButtonPadding,
            ) { Text("Remove app key") }
            if (confirm) {
                AlertDialog(
                    onDismissRequest = { confirm = false },
                    title = { Text("Remove the app key?") },
                    text = { Text("Your Discogs sign-in was made with this key, so you'll be signed out too. Nothing changes on Discogs.") },
                    confirmButton = { TextButton(onClick = { confirm = false; onRemove() }) { Text("Remove") } },
                    dismissButton = { TextButton(onClick = { confirm = false }) { Text("Keep") } },
                )
            }
        }
        null -> {
            var key by rememberSaveable { mutableStateOf("") }
            var secret by rememberSaveable { mutableStateOf("") }
            Spacer(Modifier.height(16.dp))
            Text("Your Discogs app key", style = MaterialTheme.typography.titleMedium, color = colors.onBackground)
            Spacer(Modifier.height(4.dp))
            Muted(
                "Sign-in uses a Discogs app you register yourself, so no shared secret ships inside this app. " +
                    "On discogs.com go to Settings → Developers → Create an application (any name, callback URL " +
                    "crate-scanner://oauth), then paste its Consumer Key and Consumer Secret here. " +
                    "They're checked with Discogs, then stored encrypted on this phone.",
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = key,
                onValueChange = { key = it },
                label = { Text("Consumer key") },
                singleLine = true,
                shape = MaterialTheme.shapes.small,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = secret,
                onValueChange = { secret = it },
                label = { Text("Consumer secret") },
                singleLine = true,
                shape = MaterialTheme.shapes.small,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { onSave(key, secret); secret = "" },
                enabled = key.isNotBlank() && secret.isNotBlank() && !ui.checking,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(if (ui.checking) "Checking…" else "Save app key") }
        }
    }
    ui.message?.let { Spacer(Modifier.height(8.dp)); Muted(it) }
}
