package de.lau5er.whatsthere.ui

import de.lau5er.whatsthere.R
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import de.lau5er.whatsthere.data.StoreWithLocations

@Composable
fun GeofencePermissionDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    onEnable: () -> Unit
) {
    if (!visible) return

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.store_alerts)) },
        text = {
            Text(
                stringResource(R.string.store_alerts_text)
            )
        },
        confirmButton = {
            TextButton(onClick = onEnable) { Text(stringResource(R.string.enable)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.not_now)) }
        }
    )
}

@Composable
fun LogoutConfirmationDialog(
    visible: Boolean,
    isLoggingOut: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    if (!visible) return

    AlertDialog(
        onDismissRequest = {
            if (!isLoggingOut) onDismiss()
        },
        title = { Text(stringResource(R.string.log_out_title)) },
        text = {
            Text(
                stringResource(R.string.log_out_text)
            )
        },
        confirmButton = {
            TextButton(
                enabled = !isLoggingOut,
                onClick = onConfirm
            ) {
                Text(stringResource(if (isLoggingOut) R.string.logging_out else R.string.log_out))
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isLoggingOut,
                onClick = onDismiss
            ) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
fun LogoutErrorDialog(
    message: String?,
    onDismiss: () -> Unit
) {
    if (message == null) return

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.logout_incomplete)) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) }
        }
    )
}

@Composable
fun NearbyStoreDialog(
    store: StoreWithLocations?,
    onDismiss: () -> Unit,
    onFilterList: (StoreWithLocations) -> Unit
) {
    if (store == null) return

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.near_store, store.chain.name)) },
        text = { Text(stringResource(R.string.filter_to_store)) },
        confirmButton = {
            TextButton(onClick = { onFilterList(store) }) { Text(stringResource(R.string.filter_list)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.not_now)) }
        }
    )
}
