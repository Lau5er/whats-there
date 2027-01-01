package de.lau5er.whatsthere.ui.scan

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

// Reports one barcode at a time (EAN/UPC, or only QR codes; Android only); after a code it waits for reset(). ML Kit on Android,
// BarcodeDetector (or its zxing-wasm stand-in) in the browser.
expect class BarcodeAnalyzer(qrCodes: Boolean = false, onBarcodeDetected: (String) -> Unit) {
    fun reset()
    fun close()
}

// Live back-camera picture that feeds the analyzer.
@Composable
internal expect fun CameraPreview(analyzer: BarcodeAnalyzer, retryKey: Int, onError: (String) -> Unit, modifier: Modifier = Modifier)

class CameraPermission(val granted: Boolean, val request: () -> Unit)

// Android asks for the camera permission up front; the browser asks when the camera starts.
@Composable
expect fun rememberCameraPermission(): CameraPermission
