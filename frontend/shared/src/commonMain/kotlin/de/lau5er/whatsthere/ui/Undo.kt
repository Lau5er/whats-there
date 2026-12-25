package de.lau5er.whatsthere.ui

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import de.lau5er.whatsthere.R
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

// A delete that only reaches the server once the "Undo" snackbar is gone: server deletes can't be undone.
data class PendingDelete(val id: String, val name: String)

@Composable
fun UndoDeleteSnackbars(
    deletes: Flow<PendingDelete> = emptyFlow(),
    snackbar: SnackbarHostState,
    onUndo: (String) -> Unit,
    onCommit: (String) -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(deletes) {
        deletes.collect { pending ->
            offerUndo(
                show = {
                    snackbar.showSnackbar(
                        context.getString(R.string.deleted_item, pending.name),
                        actionLabel = context.getString(R.string.undo),
                        duration = SnackbarDuration.Long
                    ) == SnackbarResult.ActionPerformed
                },
                onUndo = { onUndo(pending.id) },
                onCommit = { onCommit(pending.id) }
            )
        }
    }
}

// show() returns true when "Undo" was tapped. Leaving the screen cancels it: the delete still happens.
internal suspend fun offerUndo(show: suspend () -> Boolean, onUndo: () -> Unit, onCommit: () -> Unit) {
    var undone = false
    try {
        undone = show()
    } finally {
        if (undone) onUndo() else onCommit()
    }
}
