package de.lau5er.whatsthere.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

// Enter (browser, hardware keyboard) runs the form's main action, like a submit button on a web page.
fun Modifier.submitOnEnter(enabled: Boolean, action: () -> Unit): Modifier = onPreviewKeyEvent { event ->
    val enter = event.key == Key.Enter || event.key == Key.NumPadEnter
    if (!enter) return@onPreviewKeyEvent false
    if (event.type == KeyEventType.KeyDown && enabled) action()
    true // also swallow the key up, and Enter while the form is incomplete
}
