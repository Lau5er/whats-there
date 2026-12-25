package de.lau5er.whatsthere.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow

// The state-based text fields keep their own text; this keeps it in step with a plain String that the
// caller holds (typing reports changes, and the caller can still set or clear the text).
@Composable
fun rememberSyncedTextFieldState(value: String, onValueChange: (String) -> Unit): TextFieldState {
    val state = rememberTextFieldState(value)
    // The last text reported to the caller: when it comes back as [value] it is only the echo of typing
    // (by then the field may hold more), not a change from outside.
    val reported = remember { Reported(value) }
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    LaunchedEffect(value) {
        if (value != reported.text && state.text.toString() != value) {
            reported.text = value
            state.setTextAndPlaceCursorAtEnd(value)
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect {
            if (it != reported.text) {
                reported.text = it
                currentOnValueChange(it)
            }
        }
    }
    return state
}

private class Reported(var text: String)
