package de.lau5er.whatsthere.ui

import de.lau5er.whatsthere.resources.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import de.lau5er.whatsthere.data.StoreWithLocations
import org.jetbrains.compose.resources.stringResource

@Composable
fun GeofencePermissionDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    onEnable: () -> Unit
) {
    if (!visible) return

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.store_alerts)) },
        text = {
            Text(
                stringResource(Res.string.store_alerts_text)
            )
        },
        confirmButton = {
            TextButton(onClick = onEnable) { Text(stringResource(Res.string.enable)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.not_now)) }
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

    AppAlertDialog(
        onDismissRequest = {
            if (!isLoggingOut) onDismiss()
        },
        title = { Text(stringResource(Res.string.log_out_title)) },
        text = {
            Text(
                stringResource(Res.string.log_out_text)
            )
        },
        confirmButton = {
            TextButton(
                enabled = !isLoggingOut,
                onClick = onConfirm
            ) {
                Text(stringResource(if (isLoggingOut) Res.string.logging_out else Res.string.log_out))
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isLoggingOut,
                onClick = onDismiss
            ) { Text(stringResource(Res.string.cancel)) }
        }
    )
}

@Composable
fun LogoutErrorDialog(
    message: String?,
    onDismiss: () -> Unit
) {
    if (message == null) return

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.logout_incomplete)) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.ok)) }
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

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.near_store, store.chain.name)) },
        text = { Text(stringResource(Res.string.filter_to_store)) },
        confirmButton = {
            TextButton(onClick = { onFilterList(store) }) { Text(stringResource(Res.string.filter_list)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.not_now)) }
        }
    )
}
