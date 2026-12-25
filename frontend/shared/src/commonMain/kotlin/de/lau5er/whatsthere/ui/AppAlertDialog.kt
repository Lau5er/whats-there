package de.lau5er.whatsthere.ui

import androidx.compose.foundation.focusable
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester

// AlertDialog that takes the keyboard focus when it opens: in the browser Escape then closes it
// and Tab starts inside it, without clicking into it first.
@Composable
fun AppAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null
) {
    val focus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier.focusRequester(focus).focusable(),
        dismissButton = dismissButton,
        title = title,
        text = text
    )
    // Fails while the content is not attached yet; then Escape works after the first click.
    LaunchedEffect(Unit) { val _ = runCatching { focus.requestFocus() } }
}
