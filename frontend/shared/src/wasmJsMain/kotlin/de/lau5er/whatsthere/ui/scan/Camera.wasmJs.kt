package de.lau5er.whatsthere.ui.scan

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import de.lau5er.whatsthere.resources.Res
import de.lau5er.whatsthere.resources.camera_failed
import de.lau5er.whatsthere.resources.camera_needs_https
import kotlinx.browser.document
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.w3c.dom.HTMLVideoElement

@JsModule("@whatsthere/web/scanner.js")
private external object Scanner {
    fun scanVideo(video: HTMLVideoElement, onCode: (String) -> Unit, onError: (String) -> Unit): () -> Unit
    fun startCamera(video: HTMLVideoElement, onError: (String) -> Unit): () -> Unit
}

actual class BarcodeAnalyzer actual constructor(qrCodes: Boolean, private val onBarcodeDetected: (String) -> Unit) {
    private var detected = false
    private var stop: (() -> Unit)? = null

    internal fun attach(video: HTMLVideoElement, onError: (String) -> Unit) {
        detach()
        stop = Scanner.scanVideo(video, { code ->
            if (!detected) {
                detected = true
                onBarcodeDetected(code)
            }
        }, onError)
    }

    internal fun detach() {
        stop?.invoke()
        stop = null
    }

    actual fun reset() {
        detected = false
    }

    actual fun close() = detach()
}

// The video sits behind the Compose canvas, which is cleared over the preview area: so the buttons
// and hints the scanner draws on top of the picture stay visible (an embedded HTML element would cover them).
@Composable
internal actual fun CameraPreview(analyzer: BarcodeAnalyzer, retryKey: Int, onError: (String) -> Unit, modifier: Modifier) {
    val currentOnError = rememberUpdatedState(onError)
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val video = remember(retryKey) {
        (document.createElement("video") as HTMLVideoElement).apply {
            setAttribute("playsinline", "")
            muted = true
            style.cssText = "position: fixed; z-index: -1; object-fit: cover; background: black;"
        }
    }
    DisposableEffect(video, analyzer) {
        document.body?.appendChild(video)
        val stopCamera = Scanner.startCamera(video) { message ->
            println("Camera failed: $message")
            // getString waits for the strings to load (stringResource may still be empty here).
            scope.launch {
                currentOnError.value(getString(if (message == "insecure") Res.string.camera_needs_https else Res.string.camera_failed))
            }
        }
        analyzer.attach(video) { println("Barcode detection failed: $it") }
        onDispose {
            analyzer.detach()
            stopCamera()
            video.remove()
        }
    }
    Box(
        modifier
            .onGloballyPositioned { coordinates ->
                val bounds = coordinates.boundsInWindow()
                video.style.apply {
                    left = "${bounds.left / density}px"
                    top = "${bounds.top / density}px"
                    width = "${bounds.width / density}px"
                    height = "${bounds.height / density}px"
                }
            }
            .drawBehind { drawRect(Color.Black, blendMode = BlendMode.Clear) }
    )
}

@Composable
actual fun rememberCameraPermission(): CameraPermission = remember { CameraPermission(granted = true) {} }
