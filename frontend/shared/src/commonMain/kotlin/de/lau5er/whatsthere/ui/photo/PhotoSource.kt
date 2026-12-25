package de.lau5er.whatsthere.ui.photo

import androidx.compose.runtime.Composable

// Longest side of a photo after shrinking: sharp in the app, small to sync and store.
const val PHOTO_MAX_SIDE = 1024

// "Take photo" and "Choose photo" for this platform: camera and gallery, or camera and file in a browser.
// Calls onPhoto with a JPEG no larger than PHOTO_MAX_SIDE, onError with a message to show.
@Composable
expect fun PhotoSourceButtons(onPhoto: (ByteArray) -> Unit, onError: (String) -> Unit)
