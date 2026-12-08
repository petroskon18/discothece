package app.crate.scanner.ui.release

import app.crate.scanner.ui.theme.FlushButtonPadding
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.crate.scanner.data.local.CopyEditEntity
import app.crate.scanner.data.local.CopyRow
import app.crate.scanner.data.local.FieldEntity
import app.crate.scanner.data.local.FolderEntity
import app.crate.scanner.data.local.NoteEntity
import app.crate.scanner.data.local.WantEditEntity
import app.crate.scanner.data.local.WantEntity
import app.crate.scanner.data.outbox.TEST_FOLDER_PREFIX
import app.crate.scanner.data.outbox.isTestFolder
import app.crate.scanner.ui.library.BrassLabel
import app.crate.scanner.ui.theme.CatalogueStyle
import app.crate.scanner.ui.theme.LocalShelfColors
import java.text.DateFormat
import java.util.Date

/** Everything the copy section needs, gathered so the composable signature stays readable. */
data class OwnershipState(
    val title: String,
    val copies: List<CopyRow>,
    val notes: List<NoteEntity>,
    val fields: List<FieldEntity>,
    val folders: List<FolderEntity>,
    val edits: List<CopyEditEntity>,
    val want: WantEntity?,
    val wantEdit: WantEditEntity?,
    val testOnly: Boolean,
    val message: String?,
)

interface OwnershipActions {
    fun move(instanceId: Long, folderId: Long)
    /** Discogs has one rating per release; it's sent through the first copy. */
    fun rate(rating: Int)
    fun setField(instanceId: Long, fieldId: Long, value: String)
    fun remove(instanceId: Long)
    fun setWanted(want: Boolean)
    fun retry()
    fun discard(instanceId: Long?)
    fun dismissMessage()
}

/** Your copies (folder, rating, custom fields), editable, and wantlist status (brief 1, "Manage the library"). */
@Composable
fun Ownership(s: OwnershipState, a: OwnershipActions) {
    val colors = MaterialTheme.colorScheme
    val shelf = LocalShelfColors.current
    val df = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }

    s.message?.let { msg ->
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(msg, style = MaterialTheme.typography.bodyMedium, color = colors.error, modifier = Modifier.weight(1f))
            TextButton(onClick = a::dismissMessage, modifier = Modifier.heightIn(min = 48.dp)) { Text("OK") }
        }
    }

    if (s.copies.isNotEmpty()) {
        Text(
            if (s.copies.size == 1) "Your copy" else "Your ${s.copies.size} copies",
            style = MaterialTheme.typography.titleLarge,
            color = colors.onBackground,
        )
        Spacer(Modifier.height(4.dp))
        RatingMarks(s.copies.first().rating, a::rate)
        s.copies.forEachIndexed { i, c ->
            CopyBlock(
                copy = c,
                notes = s.notes.filter { it.instanceId == c.instanceId }.associate { it.fieldId to it.value },
                fields = s.fields,
                folders = s.folders,
                edit = s.edits.firstOrNull { it.instanceId == c.instanceId },
                testOnly = s.testOnly,
                title = s.title,
                added = c.dateAdded?.let { df.format(Date(it)) },
                a = a,
            )
            if (i < s.copies.lastIndex) HorizontalDivider(color = shelf.rule.copy(alpha = 0.6f))
        }
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = colors.outlineVariant)
        Spacer(Modifier.height(12.dp))
    }

    // Wantlist
    if (s.want != null) {
        Text("On your wantlist", style = MaterialTheme.typography.titleLarge, color = colors.onBackground)
        Spacer(Modifier.height(4.dp))
        Text(
            listOfNotNull(
                s.want.dateAdded?.let { "Since ${df.format(Date(it))}" },
                s.want.rating.takeIf { it > 0 }?.let { "rated $it/5" },
            ).joinToString(" · ").ifBlank { "Wanted" },
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        s.want.notes.takeIf { it.isNotBlank() }?.let {
            Spacer(Modifier.height(4.dp))
            Text(it, style = MaterialTheme.typography.bodyLarge, color = colors.onBackground)
        }
    }
    SyncMarker(s.wantEdit?.error, pending = s.wantEdit != null, onRetry = a::retry, onDiscard = { a.discard(null) })
    TextButton(onClick = { a.setWanted(s.want == null) }, modifier = Modifier.heightIn(min = 48.dp), contentPadding = FlushButtonPadding) {
        Text(if (s.want == null) "Add to wantlist" else "Remove from wantlist")
    }
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun CopyBlock(
    copy: CopyRow,
    notes: Map<Long, String>,
    fields: List<FieldEntity>,
    folders: List<FolderEntity>,
    edit: CopyEditEntity?,
    testOnly: Boolean,
    title: String,
    added: String?,
    a: OwnershipActions,
) {
    val colors = MaterialTheme.colorScheme
    var confirmRemove by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        // Folder: tap the brass plate to move the copy.
        var moveOpen by remember { mutableStateOf(false) }
        Box {
            Row(
                Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "Move to another folder") { moveOpen = true },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BrassLabel(copy.folderName ?: "Folder ${copy.folderId}")
                Spacer(Modifier.width(10.dp))
                Text("Move", style = MaterialTheme.typography.labelLarge, color = colors.primary)
            }
            DropdownMenu(expanded = moveOpen, onDismissRequest = { moveOpen = false }) {
                folders.filter { it.id != 0L && it.id != copy.folderId }.forEach { f ->
                    val allowed = !testOnly || (isTestFolder(f.name) && isTestFolder(copy.folderName))
                    DropdownMenuItem(
                        text = { Text(f.name) },
                        enabled = allowed,
                        onClick = { moveOpen = false; a.move(copy.instanceId, f.id) },
                    )
                }
                if (testOnly) {
                    Text(
                        "Test mode: only “$TEST_FOLDER_PREFIX…” folders",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }

        fields.forEach { f -> FieldRow(f, notes[f.id].orEmpty()) { a.setField(copy.instanceId, f.id, it) } }

        added?.let {
            Spacer(Modifier.height(6.dp))
            Text("Added $it", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        SyncMarker(edit?.error, pending = edit != null, onRetry = a::retry, onDiscard = { a.discard(copy.instanceId) })
        TextButton(onClick = { confirmRemove = true }, modifier = Modifier.heightIn(min = 48.dp), contentPadding = FlushButtonPadding) {
            Text("Remove from collection", color = colors.error)
        }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove this copy?") },
            text = { Text("This copy of “$title” will be removed from your Discogs collection, with its condition and notes. Discogs has no undo for this.") },
            confirmButton = {
                TextButton(onClick = { confirmRemove = false; a.remove(copy.instanceId) }) { Text("Remove", color = colors.error) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Keep it") } },
        )
    }
}

/** Five small record marks; tap one to rate, tap the current rating again to clear it. 48dp targets, each named. */
@Composable
private fun RatingMarks(rating: Int, onRate: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Rating",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.width(112.dp).semantics { stateDescription = if (rating > 0) "$rating of 5" else "Not rated" },
        )
        for (n in 1..5) {
            val on = n <= rating
            Box(
                Modifier.size(48.dp)
                    .clickable(role = Role.Button) { onRate(if (rating == n) 0 else n) }
                    .semantics {
                        contentDescription = if (rating == n) "Clear rating ($n of 5 now)" else "Rate $n of 5"
                        selected = on
                    },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(16.dp)) {
                    val r = size.minDimension / 2
                    if (on) {
                        drawCircle(colors.primary, r)
                        drawCircle(colors.background, r * 0.22f)
                    } else {
                        drawCircle(colors.outline, r - 1.dp.toPx() / 2, style = Stroke(1.dp.toPx()))
                    }
                }
            }
        }
    }
}

/** One custom field: dropdowns pick from Discogs' options, text fields open an editor. */
@Composable
private fun FieldRow(field: FieldEntity, value: String, onChange: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClickLabel = "Change ${field.name}") { if (field.type == "dropdown") open = true else editing = true },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(field.name, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, modifier = Modifier.width(132.dp))
            Text(
                value.ifBlank { "—" },
                style = MaterialTheme.typography.bodyMedium,
                color = if (value.isBlank()) colors.onSurfaceVariant else colors.onBackground,
                maxLines = 3,
                modifier = Modifier.weight(1f),
            )
        }
        if (field.type == "dropdown") {
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                field.options.forEach { opt ->
                    DropdownMenuItem(
                        text = { Text(opt, color = if (opt == value) colors.primary else colors.onSurface) },
                        onClick = { open = false; if (opt != value) onChange(opt) },
                    )
                }
            }
        }
    }
    if (editing) {
        // Cursor at the end of the existing text, field focused, so typing continues it.
        var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(field.name) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    minLines = (field.lines ?: 1).coerceIn(1, 4),
                    shape = MaterialTheme.shapes.small,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            },
            confirmButton = {
                TextButton(onClick = { editing = false; if (text.text != value) onChange(text.text.trim()) }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } },
        )
    }
}

/** "Waiting to sync" while Discogs hasn't confirmed; the refusal plus Retry / Discard if it said no. */
@Composable
private fun SyncMarker(error: String?, pending: Boolean, onRetry: () -> Unit, onDiscard: () -> Unit) {
    if (!pending) return
    val colors = MaterialTheme.colorScheme
    if (error == null) {
        Text("waiting to sync", style = CatalogueStyle, color = colors.primary, modifier = Modifier.padding(top = 6.dp))
    } else {
        Text("Discogs refused this change: $error", style = MaterialTheme.typography.bodyMedium, color = colors.error, modifier = Modifier.padding(top = 6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) { Text("Try again") }
            TextButton(onClick = onDiscard, modifier = Modifier.heightIn(min = 48.dp)) { Text("Undo my change") }
        }
    }
}
