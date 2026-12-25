package de.lau5er.whatsthere.ui.photo

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import de.lau5er.whatsthere.resources.Res
import de.lau5er.whatsthere.resources.cancel
import de.lau5er.whatsthere.resources.camera_failed
import de.lau5er.whatsthere.resources.choose_photo
import de.lau5er.whatsthere.resources.photo_failed
import de.lau5er.whatsthere.resources.photo_needs_https
import de.lau5er.whatsthere.resources.take_photo
import kotlin.io.encoding.Base64
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@JsModule("@whatsthere/web/photo.js")
private external object Photo {
    fun takePhoto(cancelLabel: String, shutterLabel: String, onPhoto: (String) -> Unit, onError: (String) -> Unit)
    fun pickPhoto(onPhoto: (String) -> Unit, onError: (String) -> Unit)
}

@Composable
actual fun PhotoSourceButtons(onPhoto: (ByteArray) -> Unit, onError: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val currentOnPhoto = rememberUpdatedState(onPhoto)
    val currentOnError = rememberUpdatedState(onError)
    val cancel = stringResource(Res.string.cancel)
    val shutter = stringResource(Res.string.take_photo)
    val received: (String) -> Unit = { base64 -> currentOnPhoto.value(Base64.decode(base64)) }
    fun failed(camera: Boolean): (String) -> Unit = { message ->
        println("Photo failed: $message")
        scope.launch {
            currentOnError.value(getString(when {
                message == "insecure" -> Res.string.photo_needs_https
                camera -> Res.string.camera_failed
                else -> Res.string.photo_failed
            }))
        }
    }
    TextButton(onClick = { Photo.takePhoto(cancel, shutter, received, failed(camera = true)) }) {
        Text(stringResource(Res.string.take_photo))
    }
    TextButton(onClick = { Photo.pickPhoto(received, failed(camera = false)) }) { Text(stringResource(Res.string.choose_photo)) }
}
