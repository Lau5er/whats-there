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
            var undone = false
            try {
                undone = snackbar.showSnackbar(
                    context.getString(R.string.deleted_item, pending.name),
                    actionLabel = context.getString(R.string.undo),
                    duration = SnackbarDuration.Long
                ) == SnackbarResult.ActionPerformed
            } finally {
                // Also when the screen is left while the snackbar shows: the delete still happens.
                if (undone) onUndo(pending.id) else onCommit(pending.id)
            }
        }
    }
}
