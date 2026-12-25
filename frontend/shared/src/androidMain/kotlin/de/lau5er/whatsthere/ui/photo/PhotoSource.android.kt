package de.lau5er.whatsthere.ui.photo

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import de.lau5er.whatsthere.resources.Res
import de.lau5er.whatsthere.resources.camera_failed
import de.lau5er.whatsthere.resources.choose_photo
import de.lau5er.whatsthere.resources.photo_failed
import de.lau5er.whatsthere.resources.take_photo
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

private const val JPEG_QUALITY = 85

@Composable
actual fun PhotoSourceButtons(onPhoto: (ByteArray) -> Unit, onError: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnPhoto = rememberUpdatedState(onPhoto)
    val currentOnError = rememberUpdatedState(onError)
    // The camera app writes the full picture here (a bare preview bitmap would be too small).
    val target = remember {
        val file = File(context.cacheDir, "photos").apply { mkdirs() }.resolve("capture.jpg")
        FileProvider.getUriForFile(context, "${context.packageName}.photos", file)
    }
    fun deliver(source: Uri) {
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { shrinkToJpeg(context, source) } }
                .onSuccess { currentOnPhoto.value(it) }
                .onFailure { currentOnError.value(getString(Res.string.photo_failed)) }
        }
    }
    fun cameraFailed() {
        scope.launch { currentOnError.value(getString(Res.string.camera_failed)) }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken -> if (taken) deliver(target) }
    fun openCamera() = runCatching { camera.launch(target) }.onFailure { cameraFailed() }
    // The app declares CAMERA for the scanner, so the camera app may only be started once it is granted.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) openCamera() else cameraFailed()
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked -> picked?.let(::deliver) }

    TextButton(onClick = {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (granted) openCamera() else permission.launch(Manifest.permission.CAMERA)
    }) { Text(stringResource(Res.string.take_photo)) }
    TextButton(onClick = {
        gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }) { Text(stringResource(Res.string.choose_photo)) }
}

// Decoded at the target size (ImageDecoder also turns it upright by its EXIF orientation), then JPEG.
private fun shrinkToJpeg(context: Context, uri: Uri): ByteArray {
    val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        val scale = minOf(1f, PHOTO_MAX_SIDE.toFloat() / max(info.size.width, info.size.height))
        fun scaled(side: Int) = (side * scale).roundToInt().coerceAtLeast(1)
        decoder.setTargetSize(scaled(info.size.width), scaled(info.size.height))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
    return ByteArrayOutputStream().use { out ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        out.toByteArray()
    }
}
