package app.crate.scanner.ui.scan

import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import app.crate.scanner.data.scan.Symbology
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode as MlBarcode
import com.google.mlkit.vision.common.InputImage

/** ML Kit (bundled model, works offline) over CameraX frames; retail symbologies only. */
class BarcodeAnalyzer(private val onCode: (raw: String, symbology: Symbology) -> Unit) : ImageAnalysis.Analyzer {
    private val scanner = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder()
            .setBarcodeFormats(MlBarcode.FORMAT_EAN_13, MlBarcode.FORMAT_EAN_8, MlBarcode.FORMAT_UPC_A, MlBarcode.FORMAT_UPC_E)
            .build(),
    )

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(proxy: ImageProxy) {
        val media = proxy.image
        if (media == null) { proxy.close(); return }
        scanner.process(InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees))
            .addOnSuccessListener { codes ->
                for (c in codes) {
                    val raw = c.rawValue ?: continue
                    onCode(raw, symbologyOf(c.format))
                }
            }
            .addOnCompleteListener { proxy.close() }
    }

    fun close() = scanner.close()

    private fun symbologyOf(format: Int) = when (format) {
        MlBarcode.FORMAT_EAN_13 -> Symbology.EAN13
        MlBarcode.FORMAT_EAN_8 -> Symbology.EAN8
        MlBarcode.FORMAT_UPC_A -> Symbology.UPCA
        MlBarcode.FORMAT_UPC_E -> Symbology.UPCE
        else -> Symbology.Unknown
    }
}
