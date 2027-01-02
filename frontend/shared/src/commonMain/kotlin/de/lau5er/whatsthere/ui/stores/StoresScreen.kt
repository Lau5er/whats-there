package de.lau5er.whatsthere.ui.stores

import de.lau5er.whatsthere.data.local.StoreLocationEntity
import de.lau5er.whatsthere.ui.ConfirmDialog
import de.lau5er.whatsthere.ui.SubPageTopBar
import de.lau5er.whatsthere.resources.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.lau5er.whatsthere.data.StoreWithLocations
import de.lau5er.whatsthere.network.model.AddressSuggestion
import de.lau5er.whatsthere.ui.AppAlertDialog
import de.lau5er.whatsthere.ui.readableWidth
import de.lau5er.whatsthere.ui.theme.SurfaceWhite
import de.lau5er.whatsthere.ui.theme.TextMedium
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

// A dialog opened on top of a store's management dialog.
private sealed interface StoreSubDialog {
    data class AddLocation(val store: StoreWithLocations) : StoreSubDialog
    data class EditLocation(val store: StoreWithLocations, val location: StoreLocationEntity) : StoreSubDialog
    data class DeleteStore(val store: StoreWithLocations) : StoreSubDialog
    data class DeleteLocation(val location: StoreLocationEntity) : StoreSubDialog
}

@Suppress("LongMethod") // half of it is the parameter list: everything the screen shows and reports
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoresScreen(
    stores: List<StoreWithLocations>,
    onBack: () -> Unit,
    onAddStore: (String) -> Unit,
    onUpdateStore: (String, String) -> Unit,
    onDeleteStore: (String) -> Unit,
    onAddLocation: (String, String, Double, Double, Int) -> Unit,
    onUpdateLocation: (String, String, Double, Double, Int) -> Unit,
    onDeleteLocation: (String) -> Unit,
    onSearchAddress: suspend (String) -> Result<List<AddressSuggestion>>,
    operationMessages: Flow<String> = emptyFlow()
) {
    var showAddStore by remember { mutableStateOf(false) }
    var managedStoreId by remember { mutableStateOf<String?>(null) }
    var subDialog by remember { mutableStateOf<StoreSubDialog?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(operationMessages) {
        operationMessages.collect { snackbarHostState.showSnackbar(it) }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            SubPageTopBar(stringResource(Res.string.stores), onBack = onBack, actions = {
                IconButton(onClick = { showAddStore = true }) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(Res.string.add_store))
                }
            })
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).readableWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (stores.isEmpty()) item { Text(stringResource(Res.string.no_stores), color = TextMedium) }
            items(stores, key = { it.chain.id }) { store -> StoreCard(store, onEdit = { managedStoreId = store.chain.id }) }
        }
    }

    if (showAddStore) {
        AddStoreDialog(
            initialName = "",
            onDismiss = { showAddStore = false },
            onConfirm = {
                onAddStore(it)
                showAddStore = false
            }
        )
    }
    stores.firstOrNull { it.chain.id == managedStoreId }?.let { store ->
        StoreManagementDialog(
            store = store,
            onDismiss = { managedStoreId = null },
            onSaveName = { name -> onUpdateStore(store.chain.id, name) },
            onAddLocation = { subDialog = StoreSubDialog.AddLocation(store) },
            onEditLocation = { id -> store.location(id)?.let { subDialog = StoreSubDialog.EditLocation(store, it) } },
            onDeleteLocation = { id -> store.location(id)?.let { subDialog = StoreSubDialog.DeleteLocation(it) } },
            onDeleteStore = { subDialog = StoreSubDialog.DeleteStore(store) }
        )
    }
    val close = { subDialog = null }
    when (val d = subDialog) {
        is StoreSubDialog.AddLocation -> StoreLocationDialog(
            store = d.store,
            initialLocation = null,
            onDismiss = close,
            onSearchAddress = onSearchAddress,
            onConfirm = { name, latitude, longitude, radius ->
                onAddLocation(d.store.chain.id, name, latitude, longitude, radius)
                close()
            }
        )
        is StoreSubDialog.EditLocation -> StoreLocationDialog(
            store = d.store,
            initialLocation = d.location,
            onDismiss = close,
            onSearchAddress = onSearchAddress,
            onConfirm = { name, latitude, longitude, radius ->
                onUpdateLocation(d.location.id, name, latitude, longitude, radius)
                close()
            }
        )
        is StoreSubDialog.DeleteStore -> ConfirmDialog(
            title = stringResource(Res.string.delete_list_title, d.store.chain.name),
            text = pluralStringResource(Res.plurals.delete_store_text, d.store.locations.size, d.store.locations.size),
            confirmLabel = stringResource(Res.string.delete),
            onDismiss = close
        ) {
            onDeleteStore(d.store.chain.id)
            close()
            managedStoreId = null
        }
        is StoreSubDialog.DeleteLocation -> ConfirmDialog(
            title = stringResource(Res.string.delete_location_title),
            text = stringResource(Res.string.delete_list_title, d.location.name),
            confirmLabel = stringResource(Res.string.delete),
            onDismiss = close
        ) {
            onDeleteLocation(d.location.id)
            close()
        }
        null -> Unit
    }
}

private fun StoreWithLocations.location(id: String) = locations.firstOrNull { it.id == id }

@Composable
private fun StoreCard(store: StoreWithLocations, onEdit: () -> Unit) = Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(8.dp),
    colors = CardDefaults.cardColors(containerColor = SurfaceWhite)
) {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(store.chain.name, style = MaterialTheme.typography.titleMedium)
            IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, contentDescription = stringResource(Res.string.edit_store)) }
        }
        if (store.locations.isEmpty()) Text(stringResource(Res.string.no_locations), color = TextMedium)
        store.locations.forEach { Text(it.name, style = MaterialTheme.typography.bodyMedium, color = TextMedium) }
    }
}

@Composable
private fun StoreManagementDialog(
    store: StoreWithLocations,
    onDismiss: () -> Unit,
    onSaveName: (String) -> Unit,
    onAddLocation: () -> Unit,
    onEditLocation: (String) -> Unit,
    onDeleteLocation: (String) -> Unit,
    onDeleteStore: () -> Unit
) {
    var name by remember(store.chain.id) { mutableStateOf(store.chain.name) }
    AppAlertDialog(
        hasInput = true,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.edit_named, store.chain.name)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(200) },
                    label = { Text(stringResource(Res.string.store_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { onSaveName(name.trim()) },
                    enabled = name.isNotBlank() && name.trim() != store.chain.name
                ) { Text(stringResource(Res.string.save_name)) }

                Text(stringResource(Res.string.locations), style = MaterialTheme.typography.titleSmall)
                if (store.locations.isEmpty()) {
                    Text(stringResource(Res.string.no_locations), color = TextMedium)
                }
                store.locations.forEach { location ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(location.name, style = MaterialTheme.typography.bodyMedium)
                            Text(stringResource(Res.string.radius_m, location.radiusMeters), color = TextMedium)
                        }
                        IconButton(onClick = { onEditLocation(location.id) }) {
                            Icon(Icons.Default.Edit, contentDescription = stringResource(Res.string.edit_location))
                        }
                        IconButton(onClick = { onDeleteLocation(location.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(Res.string.delete_location_title))
                        }
                    }
                }
                TextButton(onClick = onAddLocation) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Text(stringResource(Res.string.add_location))
                }
                TextButton(onClick = onDeleteStore) {
                    Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Text(stringResource(Res.string.delete_store), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.done)) } }
    )
}

@Composable
private fun AddStoreDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    AppAlertDialog(
        hasInput = true,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initialName.isEmpty()) Res.string.add_store else Res.string.edit_store)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(200) },
                label = { Text(stringResource(Res.string.store_chain_name)) },
                singleLine = true
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name.trim()) },
                enabled = name.isNotBlank() && name.length <= 200
            ) {
                Text(stringResource(if (initialName.isEmpty()) Res.string.add else Res.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } }
    )
}
