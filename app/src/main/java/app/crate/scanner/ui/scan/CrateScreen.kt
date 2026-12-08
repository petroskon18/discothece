package app.crate.scanner.ui.scan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crate.scanner.data.local.ScanEntity
import app.crate.scanner.ui.theme.CatalogueStyle
import java.text.DateFormat
import java.util.Date

/** What's been scanned and not yet added. Phase 6 adds the Discogs lookup and "Add all ready". */
@Composable
fun CrateScreen(onBack: () -> Unit, onScan: () -> Unit, vm: CrateViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val typedMessage by vm.typedMessage.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    var confirmClear by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text("Back") }
            Spacer(Modifier.weight(1f))
            if (ui.scans.isNotEmpty()) {
                TextButton(onClick = { confirmClear = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Empty the crate", color = colors.onSurfaceVariant)
                }
            }
        }
        Text("Crate", style = MaterialTheme.typography.headlineLarge, color = colors.onBackground, modifier = Modifier.padding(horizontal = 24.dp))
        Text(
            when {
                !ui.loaded -> " "
                ui.scans.isEmpty() -> "empty"
                ui.copies == ui.scans.size -> "${ui.scans.size} ${plural(ui.scans.size, "record")} · waiting for lookup"
                else -> "${ui.scans.size} ${plural(ui.scans.size, "record")} · ${ui.copies} copies · waiting for lookup"
            },
            style = CatalogueStyle, color = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp),
        )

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

        if (ui.loaded && ui.scans.isEmpty()) {
            Column(Modifier.weight(1f).padding(24.dp)) {
                Text("Nothing in the crate", style = MaterialTheme.typography.headlineMedium, color = colors.onBackground)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Scan a stack of records one after another. Each barcode lands here, ready to look up and add to Discogs.",
                    style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp)) {
                items(ui.scans, key = { it.id }) { s ->
                    ScanRow(s, onAddCopy = { vm.addCopy(s.id) }, onRemoveCopy = { vm.removeCopy(s.id) }, onRemove = { vm.remove(s.id) })
                    HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = colors.outline)
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!typing) {
                TextButton(onClick = { typing = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Type a barcode") }
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = onScan, shape = MaterialTheme.shapes.small, modifier = Modifier.heightIn(min = 52.dp)) {
                Text(if (ui.scans.isEmpty()) "Scan records" else "Scan more")
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Empty the crate?") },
            text = { Text("This removes ${ui.scans.size} scanned ${plural(ui.scans.size, "barcode")} from this phone. Nothing on Discogs changes.") },
            confirmButton = { TextButton(onClick = { vm.clear(); confirmClear = false }) { Text("Empty") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Keep") } },
            shape = MaterialTheme.shapes.large,
        )
    }
}

@Composable
private fun ScanRow(s: ScanEntity, onAddCopy: () -> Unit, onRemoveCopy: () -> Unit, onRemove: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(s.raw, style = CatalogueStyle.copy(fontSize = MaterialTheme.typography.titleMedium.fontSize), color = colors.onBackground)
            Spacer(Modifier.height(2.dp))
            Text(
                buildString {
                    append(DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(s.scannedAt)))
                    if (s.source == "Typed") append(" · typed")
                    if (s.copies > 1) append(" · ${s.copies} copies")
                },
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
            )
        }
        if (s.copies > 1) {
            TextButton(onClick = onRemoveCopy, modifier = Modifier.heightIn(min = 48.dp)) { Text("−1") }
        }
        TextButton(onClick = onAddCopy, modifier = Modifier.heightIn(min = 48.dp)) { Text("+1 copy") }
        Spacer(Modifier.width(4.dp))
        TextButton(onClick = onRemove, modifier = Modifier.heightIn(min = 48.dp)) { Text("Remove", color = colors.onSurfaceVariant) }
    }
}

private fun plural(n: Int, word: String) = if (n == 1) word else word + "s"
