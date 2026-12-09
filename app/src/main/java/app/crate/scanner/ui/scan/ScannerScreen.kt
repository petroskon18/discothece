package app.crate.scanner.ui.scan

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crate.scanner.data.scan.ScanResult
import app.crate.scanner.ui.theme.CatalogueStyle
import app.crate.scanner.ui.theme.ScannerColors
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

/**
 * Batch scanning: the camera stays live and every new code drops into the crate with a tick.
 * Nothing to tap between records.
 */
@Composable
fun ScannerScreen(onDone: () -> Unit, onReview: () -> Unit, onPhoto: () -> Unit = {}, vm: ScannerViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val ui by vm.ui.collectAsStateWithLifecycle()
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var askedOnce by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; askedOnce = true }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.CAMERA) }

    // Haptics and sound for each event, including codes injected over adb while this screen is open.
    val view = LocalView.current
    val feedback = remember { Feedback() }
    DisposableEffect(Unit) { onDispose { feedback.close() } }
    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is ScanResult.Added -> feedback.added(view, vm.ui.value.sound)
                is ScanResult.AlreadyInCrate -> feedback.alreadyInCrate(view, vm.ui.value.sound)
                else -> Unit
            }
        }
    }

    var torchOn by remember { mutableStateOf(false) }
    var camera by remember { mutableStateOf<Camera?>(null) }

    Column(Modifier.fillMaxSize().background(ScannerColors.Panel)) {
        Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black)) {
            if (granted) {
                CameraPreview(onCamera = { camera = it }, onCode = vm::onDetected)
                Viewfinder(Modifier.align(Alignment.Center))
            } else {
                NoCamera(
                    askedOnce = askedOnce,
                    onAsk = { ask.launch(Manifest.permission.CAMERA) },
                    onOpenSettings = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                        )
                    },
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            Row(
                Modifier.fillMaxWidth().background(ScannerColors.Scrim).statusBarsPadding().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TopAction("Done", onDone)
                Spacer(Modifier.weight(1f))
                if (camera?.cameraInfo?.hasFlashUnit() == true) {
                    TopAction(if (torchOn) "Light on" else "Light off") {
                        torchOn = !torchOn
                        camera?.cameraControl?.enableTorch(torchOn)
                    }
                }
                TopAction(if (ui.sound) "Sound on" else "Sound off") { vm.setSound(!ui.sound) }
            }
        }
        Panel(ui, onAddCopy = vm::addCopy, onReview = onReview, onPhoto = onPhoto)
    }
}

@Composable
private fun CameraPreview(onCamera: (Camera) -> Unit, onCode: (String, app.crate.scanner.data.scan.Symbology) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val executor = remember { Executors.newSingleThreadExecutor() }
    val analyzer = remember { BarcodeAnalyzer(onCode) }
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            keepScreenOn = true
        }
    }

    DisposableEffect(owner) {
        var provider: ProcessCameraProvider? = null
        scope.launch {
            val p = ProcessCameraProvider.awaitInstance(context).also { provider = it }
            val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setResolutionStrategy(ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                        .build(),
                )
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also { it.setAnalyzer(executor, analyzer) }
            p.unbindAll()
            val cam = p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            // A little zoom lets the phone sit far enough from the sleeve to stay in focus.
            val max = cam.cameraInfo.zoomState.value?.maxZoomRatio ?: 1f
            cam.cameraControl.setZoomRatio(minOf(1.6f, max))
            onCamera(cam)
            // Tap to focus on a barcode that's very close.
            previewView.setOnTouchListener { v, ev ->
                if (ev.action == android.view.MotionEvent.ACTION_UP) {
                    val point = previewView.meteringPointFactory.createPoint(ev.x, ev.y)
                    cam.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
                    v.performClick()
                }
                true
            }
        }
        onDispose {
            provider?.unbindAll()
            analyzer.close()
            executor.shutdown()
        }
    }

    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
}

/** Corner marks only: a frame to aim with, not a box that hides the picture. */
@Composable
private fun Viewfinder(modifier: Modifier) {
    Canvas(modifier.size(width = 280.dp, height = 170.dp)) {
        val l = 28.dp.toPx(); val s = 3.dp.toPx(); val c = ScannerColors.Mark
        val w = size.width; val h = size.height
        fun mark(x: Float, y: Float, dx: Float, dy: Float) {
            drawLine(c, Offset(x, y), Offset(x + dx * l, y), s, StrokeCap.Square)
            drawLine(c, Offset(x, y), Offset(x, y + dy * l), s, StrokeCap.Square)
        }
        mark(0f, 0f, 1f, 1f); mark(w, 0f, -1f, 1f); mark(0f, h, 1f, -1f); mark(w, h, -1f, -1f)
    }
}

@Composable
private fun TopAction(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(label, color = ScannerColors.Ink)
    }
}

@Composable
private fun Panel(ui: ScannerUi, onAddCopy: (Long) -> Unit, onReview: () -> Unit, onPhoto: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(ScannerColors.Panel).navigationBarsPadding().padding(horizontal = 24.dp, vertical = 20.dp)) {
        Text(
            "${ui.count} in the crate",
            style = MaterialTheme.typography.headlineMedium,
            color = ScannerColors.Ink,
        )
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            when (val last = ui.last) {
                null -> Text("Hold a barcode inside the corners.", color = ScannerColors.InkSoft, style = MaterialTheme.typography.bodyMedium)
                is LastScan.Added -> {
                    Text(last.scan.raw, style = CatalogueStyle, color = ScannerColors.Ink)
                    Spacer(Modifier.width(12.dp))
                    Text("added", style = MaterialTheme.typography.bodyMedium, color = ScannerColors.InkSoft)
                }
                is LastScan.AlreadyInCrate -> {
                    Column(Modifier.weight(1f)) {
                        Text(last.scan.raw, style = CatalogueStyle, color = ScannerColors.Ink)
                        Text(
                            if (last.copies > 1) "already in the crate · ${last.copies} copies" else "already in the crate",
                            style = MaterialTheme.typography.bodyMedium, color = ScannerColors.InkSoft,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TextButton(onClick = { onAddCopy(last.scan.id) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("+1 copy", color = ScannerColors.Accent)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = onReview,
            enabled = ui.count > 0,
            shape = MaterialTheme.shapes.small,
            colors = ButtonDefaults.buttonColors(containerColor = ScannerColors.Accent, contentColor = ScannerColors.Panel),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) { Text("Review the crate") }
        TextButton(onClick = onPhoto, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("No barcode? Photograph the label", color = ScannerColors.Accent)
        }
    }
}

@Composable
private fun NoCamera(askedOnce: Boolean, onAsk: () -> Unit, onOpenSettings: () -> Unit, modifier: Modifier) {
    Column(modifier.padding(32.dp), horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("The scanner needs the camera", style = MaterialTheme.typography.headlineMedium, color = ScannerColors.Ink)
        Text(
            "Barcodes are read on the phone; no pictures are kept or sent anywhere.",
            style = MaterialTheme.typography.bodyMedium, color = ScannerColors.InkSoft,
        )
        TextButton(onClick = if (askedOnce) onOpenSettings else onAsk, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(if (askedOnce) "Open app settings" else "Allow camera", color = ScannerColors.Accent)
        }
    }
}
