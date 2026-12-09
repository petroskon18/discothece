package app.crate.scanner.ui.photo

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.view.HapticFeedbackConstants
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crate.scanner.data.photo.FoundLine
import androidx.compose.ui.text.style.TextOverflow
import app.crate.scanner.data.photo.MatchResult
import app.crate.scanner.data.photo.RankedMatch
import app.crate.scanner.data.scan.splitSearchTitle
import app.crate.scanner.data.scan.yearInt
import app.crate.scanner.data.sync.stripDisambiguation
import coil3.compose.AsyncImage
import app.crate.scanner.ui.theme.CatalogueStyle
import app.crate.scanner.ui.theme.ScannerColors
import kotlinx.coroutines.launch
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * No barcode: photograph the centre label or the back of the sleeve and read its text on the
 * phone. The photo is only held while this screen is open; it isn't saved or uploaded.
 */
@Composable
fun PhotoScreen(onBack: () -> Unit, vm: PhotoViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    var note by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(vm) {
        vm.added.collectLatest { note = it; delay(5_000); note = null }
    }
    Column(Modifier.fillMaxSize().background(ScannerColors.Panel)) {
        when (val s = state) {
            PhotoState.Aiming -> Aim(onBack, note, onPhoto = vm::read)
            is PhotoState.Reading -> Result(s.photo, null, null, null, null, failed = false, onChoose = {}, onAdd = {}, onRetake = vm::retake, onDone = onBack)
            is PhotoState.Read -> Result(s.photo, s.lines, s.millis, s.matches, s.chosen, failed = false, onChoose = vm::choose, onAdd = vm::addToCrate, onRetake = vm::retake, onDone = onBack)
            is PhotoState.Failed -> Result(s.photo, null, null, null, null, failed = true, onChoose = {}, onAdd = {}, onRetake = vm::retake, onDone = onBack)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.Aim(onBack: () -> Unit, note: String?, onPhoto: (Bitmap) -> Unit) {
    val context = LocalContext.current
    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var torchOn by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val view = LocalView.current

    Box(Modifier.weight(1f).fillMaxWidth().background(androidx.compose.ui.graphics.Color.Black)) {
        if (granted) {
            PhotoCamera(onReady = { c, cap -> camera = c; capture = cap })
            LabelGuide(Modifier.align(Alignment.Center))
        } else {
            Text(
                "Allow the camera from the scanner first.",
                color = ScannerColors.Ink, style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.align(Alignment.Center).padding(32.dp),
            )
        }
        Row(
            Modifier.fillMaxWidth().background(ScannerColors.Scrim).statusBarsPadding().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TopAction("Back", onBack)
            Spacer(Modifier.weight(1f))
            if (camera?.cameraInfo?.hasFlashUnit() == true) {
                TopAction(if (torchOn) "Light on" else "Light off") {
                    torchOn = !torchOn
                    camera?.cameraControl?.enableTorch(torchOn)
                }
            }
        }
    }
    Column(
        Modifier.fillMaxWidth().background(ScannerColors.Panel).navigationBarsPadding().padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Photograph the label", style = MaterialTheme.typography.headlineMedium, color = ScannerColors.Ink, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(4.dp))
        Text(
            note ?: "Fill the circle with the centre label, or photograph the back of the sleeve. Hold still; glare hides text.",
            style = MaterialTheme.typography.bodyMedium, color = if (note != null) ScannerColors.Accent else ScannerColors.InkSoft,
            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        )
        Spacer(Modifier.height(16.dp))
        Shutter(enabled = capture != null && !busy) {
            val cap = capture ?: return@Shutter
            busy = true
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            cap.takePicture(ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val bmp = image.upright()
                    image.close()
                    busy = false
                    onPhoto(bmp)
                }
                override fun onError(e: ImageCaptureException) { busy = false }
            })
        }
    }
}

private fun ImageProxy.upright(): Bitmap {
    val b = toBitmap()
    val deg = imageInfo.rotationDegrees
    if (deg == 0) return b
    return Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(deg.toFloat()) }, true)
}

@Composable
private fun PhotoCamera(onReady: (Camera, ImageCapture) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val previewView = remember {
        PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER; keepScreenOn = true }
    }
    DisposableEffect(owner) {
        var provider: ProcessCameraProvider? = null
        scope.launch {
            val p = ProcessCameraProvider.awaitInstance(context).also { provider = it }
            val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
            val capture = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build()
            p.unbindAll()
            val cam = p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
            onReady(cam, capture)
            previewView.setOnTouchListener { v, ev ->
                if (ev.action == android.view.MotionEvent.ACTION_UP) {
                    cam.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(previewView.meteringPointFactory.createPoint(ev.x, ev.y)).build())
                    v.performClick()
                }
                true
            }
        }
        onDispose { provider?.unbindAll() }
    }
    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
}

/** A thin ring the size of a centre label, with a dot for the spindle hole. */
@Composable
private fun LabelGuide(modifier: Modifier) {
    Canvas(modifier.size(260.dp)) {
        val r = size.minDimension / 2
        drawCircle(ScannerColors.Mark, r - 2.dp.toPx(), style = Stroke(2.dp.toPx()))
        drawCircle(ScannerColors.Mark, 4.dp.toPx(), center = Offset(size.width / 2, size.height / 2))
    }
}

@Composable
private fun Shutter(enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(76.dp)
            .border(3.dp, if (enabled) ScannerColors.Ink else ScannerColors.InkSoft, CircleShape)
            .padding(7.dp)
            .clip(CircleShape)
            .background(if (enabled) ScannerColors.Ink else ScannerColors.InkSoft)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Take photo" },
    )
}

@Composable
private fun Result(
    photo: Bitmap, lines: List<FoundLine>?, millis: Long?, matches: MatchResult?, chosen: Long?, failed: Boolean,
    onChoose: (Long) -> Unit, onAdd: () -> Unit, onRetake: () -> Unit, onDone: () -> Unit,
) {
    val image = remember(photo) { photo.asImageBitmap() }
    val found = (matches as? MatchResult.Matches)?.matches.orEmpty()
    val readSeconds = "%.1f".format((millis ?: 0) / 1000f)
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            TopAction("Done", onDone)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 24.dp, vertical = 8.dp)) {
            item {
                Image(
                    image, contentDescription = "The photo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth(0.6f).aspectRatio(1f).clip(MaterialTheme.shapes.extraSmall),
                )
                Spacer(Modifier.height(20.dp))
                Text(
                    when {
                        failed -> "Couldn't read this photo"
                        lines == null -> "Reading the text…"
                        lines.isEmpty() -> "No text found"
                        matches == null -> "Searching Discogs…"
                        found.size == 1 -> "1 possible match"
                        found.isNotEmpty() -> "${found.size} possible matches"
                        else -> "No match found"
                    },
                    style = MaterialTheme.typography.headlineMedium, color = ScannerColors.Ink,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        failed || lines?.isEmpty() == true -> "Try more light, less glare, and hold the phone a little further away so the text is sharp."
                        lines == null -> "On the phone; nothing is uploaded."
                        matches == null -> "Read on the phone in $readSeconds s. Looking for the catalogue number and names."
                        found.isNotEmpty() -> "Most likely first. Tap the right one and add it to the crate, or add it and choose later."
                        matches is MatchResult.NothingToSearch -> "Nothing in the text looked like a catalogue number or a name. Try the catalogue number on the spine or the label."
                        matches is MatchResult.Offline -> "No connection. The text is below; try again when you're online."
                        matches is MatchResult.SignedOut -> "Sign in to Discogs in Settings to search."
                        matches is MatchResult.Problem -> "Discogs answered ${matches.code}. Try again in a moment."
                        else -> "Discogs has nothing for this text. A sharper photo, or the catalogue number on the spine, may do better."
                    },
                    style = MaterialTheme.typography.bodyMedium, color = ScannerColors.InkSoft,
                )
                Spacer(Modifier.height(16.dp))
            }
            items(found, key = { it.result.id }) { m -> PhotoMatchRow(m, selected = m.result.id == chosen) { onChoose(m.result.id) } }
            if (!lines.isNullOrEmpty()) {
                item {
                    Spacer(Modifier.height(if (found.isEmpty()) 0.dp else 24.dp))
                    Text("TEXT READ", style = MaterialTheme.typography.labelMedium, color = ScannerColors.InkSoft)
                    Spacer(Modifier.height(4.dp))
                }
            }
            items(lines.orEmpty()) { l ->
                Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(l.text, style = CatalogueStyle, color = ScannerColors.Ink, modifier = Modifier.weight(1f))
                    turnLabel(l.rotation)?.let {
                        Spacer(Modifier.width(12.dp))
                        Text(it, style = MaterialTheme.typography.labelMedium, color = ScannerColors.InkSoft)
                    }
                }
                HorizontalDivider(color = ScannerColors.InkSoft.copy(alpha = 0.25f))
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Until the search is done, retaking is the only move; then adding is the main one.
            val canAdd = lines != null && (lines.isEmpty() || matches != null) && !failed
            if (canAdd) {
                OutlinedButton(
                    onClick = onRetake,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, ScannerColors.InkSoft),
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                ) { Text("Take another", color = ScannerColors.Ink) }
            }
            Button(
                onClick = if (canAdd) onAdd else onRetake,
                shape = MaterialTheme.shapes.small,
                colors = ButtonDefaults.buttonColors(containerColor = ScannerColors.Accent, contentColor = ScannerColors.Panel),
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            ) {
                Text(
                    when {
                        !canAdd -> "Take another"
                        chosen != null -> "Add to crate"
                        found.isNotEmpty() -> "Choose later"
                        else -> "Search later"
                    },
                )
            }
        }
    }
}

/** One candidate release; tapping picks it (tap again to unpick). */
@Composable
private fun PhotoMatchRow(m: RankedMatch, selected: Boolean, onClick: () -> Unit) {
    val r = m.result
    val (artist, title) = splitSearchTitle(r.title)
    val details = listOf(
        r.label.firstOrNull()?.let(::stripDisambiguation).orEmpty(),
        r.catno.orEmpty().takeUnless { it.equals("none", ignoreCase = true) }.orEmpty(),
        r.country.orEmpty(),
        r.yearInt().takeIf { it > 0 }?.toString().orEmpty(),
    ).filter { it.isNotBlank() }.joinToString(" · ")
    Row(
        Modifier.fillMaxWidth()
            .clip(MaterialTheme.shapes.extraSmall)
            .background(if (selected) ScannerColors.Ink.copy(alpha = 0.12f) else androidx.compose.ui.graphics.Color.Transparent)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
    ) {
        Box(Modifier.size(64.dp).clip(MaterialTheme.shapes.extraSmall).background(ScannerColors.InkSoft.copy(alpha = 0.2f))) {
            if (r.thumb.isNotBlank()) AsyncImage(model = r.thumb, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = ScannerColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (artist.isNotBlank()) Text(artist, style = MaterialTheme.typography.bodyMedium, color = ScannerColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (details.isNotBlank()) Text(details, style = CatalogueStyle, color = ScannerColors.InkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val format = r.format.distinct().joinToString(", ")
            if (format.isNotBlank()) Text(format, style = MaterialTheme.typography.bodySmall, color = ScannerColors.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (m.reasons.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(m.reasons.joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = ScannerColors.Accent)
            }
        }
    }
}

private fun turnLabel(rotation: Int) = when (rotation) {
    90, 270 -> "sideways"
    180 -> "upside down"
    else -> null
}

@Composable
private fun TopAction(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) { Text(label, color = ScannerColors.Ink) }
}
