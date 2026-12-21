package de.lau5er.whatsthere.ui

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
        title = { Text("Store alerts") },
        text = {
            Text(
                "Allow location access while the app is open to detect saved store locations " +
                    "and offer their shopping-list filter."
            )
        },
        confirmButton = {
            TextButton(onClick = onEnable) { Text("Enable") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Not now") }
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
        title = { Text("Log out?") },
        text = {
            Text(
                "Your synced data stays on the server. Cached data on this device " +
                    "will be cleared; changes that have not synced yet will be lost."
            )
        },
        confirmButton = {
            TextButton(
                enabled = !isLoggingOut,
                onClick = onConfirm
            ) {
                Text(if (isLoggingOut) "Logging out…" else "Log out")
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isLoggingOut,
                onClick = onDismiss
            ) { Text("Cancel") }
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
        title = { Text("Logout incomplete") },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("OK") }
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
        title = { Text("You are near ${store.chain.name}") },
        text = { Text("Filter the shopping list to this store?") },
        confirmButton = {
            TextButton(onClick = { onFilterList(store) }) { Text("Filter list") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Not now") }
        }
    )
}
