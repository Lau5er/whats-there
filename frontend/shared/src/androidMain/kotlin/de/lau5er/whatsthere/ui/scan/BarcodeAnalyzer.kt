package de.lau5er.whatsthere.ui.scan

import androidx.annotation.OptIn
import androidx.annotation.RequiresOptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.atomic.AtomicBoolean

actual class BarcodeAnalyzer actual constructor(
    qrCodes: Boolean,
    private val onBarcodeDetected: (String) -> Unit
) : ImageAnalysis.Analyzer {

    private val scanner: BarcodeScanner = BarcodeScanning.getClient(if (qrCodes) qrOptions else scannerOptions)

    private val detected = AtomicBoolean(false)

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        if (mediaImage == null || detected.get()) {
            imageProxy.close()
            return
        }

        val inputImage = InputImage.fromMediaImage(
            mediaImage,
            imageProxy.imageInfo.rotationDegrees
        )

        scanner.process(inputImage)
            .addOnSuccessListener { barcodes ->
                val rawValue = barcodes
                    .firstOrNull { !it.rawValue.isNullOrEmpty() }
                    ?.rawValue
                if (rawValue != null && detected.compareAndSet(false, true)) {
                    onBarcodeDetected(rawValue)
                }
            }
            .addOnCompleteListener {
                imageProxy.close()
            }
    }

    /** Allows detection again (e.g. after the pending dialog was dismissed). */
    actual fun reset() {
        detected.set(false)
    }

    actual fun close() {
        scanner.close()
    }
}

private val qrOptions = BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()

// Product codes only (EAN/UPC); also used by the scanner's device test.
internal val scannerOptions: BarcodeScannerOptions = BarcodeScannerOptions.Builder()
    .setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E)
    .build()
