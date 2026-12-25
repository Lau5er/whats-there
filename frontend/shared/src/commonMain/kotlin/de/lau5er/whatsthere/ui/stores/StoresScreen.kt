package de.lau5er.whatsthere.ui.stores

import de.lau5er.whatsthere.ui.theme.OnTurquoise
import de.lau5er.whatsthere.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import de.lau5er.whatsthere.network.model.AddressSuggestion
import de.lau5er.whatsthere.data.StoreWithLocations
import de.lau5er.whatsthere.ui.theme.SurfaceWhite
import de.lau5er.whatsthere.ui.theme.TextMedium
import de.lau5er.whatsthere.ui.theme.Turquoise
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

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
    var editingStoreId by remember { mutableStateOf<String?>(null) }
    var locationStoreId by remember { mutableStateOf<String?>(null) }
    var editingLocationId by remember { mutableStateOf<String?>(null) }
    var deletingStoreId by remember { mutableStateOf<String?>(null) }
    var deletingLocationId by remember { mutableStateOf<String?>(null) }
    val editingStore = stores.firstOrNull { it.chain.id == editingStoreId }
    val locationStore = stores.firstOrNull { it.chain.id == locationStoreId }
    val editingLocation = stores.asSequence().flatMap { it.locations.asSequence() }
        .firstOrNull { it.id == editingLocationId }
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(operationMessages) {
        operationMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.stores), color = OnTurquoise) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = OnTurquoise)
                    }
                },
                actions = {
                    IconButton(onClick = { showAddStore = true }) {
                        Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_store), tint = OnTurquoise)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Turquoise)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (stores.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.no_stores),
                        color = TextMedium
                    )
                }
            }
            items(stores, key = { it.chain.id }) { store ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(store.chain.name, style = MaterialTheme.typography.titleMedium)
                            IconButton(onClick = { editingStoreId = store.chain.id }) {
                                Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.edit_store))
                            }
                        }
                        if (store.locations.isEmpty()) {
                            Text(stringResource(R.string.no_locations), color = TextMedium)
                        } else {
                            store.locations.forEach { location ->
                                Text(
                                    text = location.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMedium
                                )
                            }
                        }
                    }
                }
            }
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
    editingStore?.let { store ->
        StoreManagementDialog(
            store = store,
            onDismiss = { editingStoreId = null },
            onSaveName = { name -> onUpdateStore(store.chain.id, name) },
            onAddLocation = { locationStoreId = store.chain.id },
            onEditLocation = { editingLocationId = it },
            onDeleteLocation = { deletingLocationId = it },
            onDeleteStore = { deletingStoreId = store.chain.id }
        )
    }
    locationStore?.let { store ->
        StoreLocationDialog(
            store = store,
            initialLocation = null,
            onDismiss = { locationStoreId = null },
            onSearchAddress = onSearchAddress,
            onConfirm = { name, latitude, longitude, radius ->
                onAddLocation(store.chain.id, name, latitude, longitude, radius)
                locationStoreId = null
            }
        )
    }
    editingLocation?.let { location ->
        val store = stores.firstOrNull { it.chain.id == location.storeId }
        if (store != null) {
        StoreLocationDialog(
            store = store,
            initialLocation = location,
            onDismiss = { editingLocationId = null },
            onSearchAddress = onSearchAddress,
            onConfirm = { name, latitude, longitude, radius ->
                onUpdateLocation(location.id, name, latitude, longitude, radius)
                editingLocationId = null
            }
        )
        }
    }
    deletingStoreId?.let { storeId ->
        val store = stores.firstOrNull { it.chain.id == storeId }
        if (store != null) {
            AlertDialog(
                onDismissRequest = { deletingStoreId = null },
                title = { Text(stringResource(R.string.delete_list_title, store.chain.name)) },
                text = { Text(pluralStringResource(R.plurals.delete_store_text, store.locations.size, store.locations.size)) },
                confirmButton = {
                    Button(onClick = {
                        onDeleteStore(storeId)
                        deletingStoreId = null
                        editingStoreId = null
                    }) { Text(stringResource(R.string.delete)) }
                },
                dismissButton = {
                    TextButton(onClick = { deletingStoreId = null }) { Text(stringResource(R.string.cancel)) }
                }
            )
        }
    }
    deletingLocationId?.let { locationId ->
        val location = stores.asSequence().flatMap { it.locations.asSequence() }
            .firstOrNull { it.id == locationId }
        if (location != null) {
            AlertDialog(
                onDismissRequest = { deletingLocationId = null },
                title = { Text(stringResource(R.string.delete_location_title)) },
                text = { Text(stringResource(R.string.delete_list_title, location.name)) },
                confirmButton = {
                    Button(onClick = {
                        onDeleteLocation(locationId)
                        deletingLocationId = null
                    }) { Text(stringResource(R.string.delete)) }
                },
                dismissButton = {
                    TextButton(onClick = { deletingLocationId = null }) { Text(stringResource(R.string.cancel)) }
                }
            )
        }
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_named, store.chain.name)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(200) },
                    label = { Text(stringResource(R.string.store_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { onSaveName(name.trim()) },
                    enabled = name.isNotBlank() && name.trim() != store.chain.name
                ) { Text(stringResource(R.string.save_name)) }

                Text(stringResource(R.string.locations), style = MaterialTheme.typography.titleSmall)
                if (store.locations.isEmpty()) {
                    Text(stringResource(R.string.no_locations), color = TextMedium)
                }
                store.locations.forEach { location ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(location.name, style = MaterialTheme.typography.bodyMedium)
                            Text(stringResource(R.string.radius_m, location.radiusMeters), color = TextMedium)
                        }
                        IconButton(onClick = { onEditLocation(location.id) }) {
                            Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.edit_location))
                        }
                        IconButton(onClick = { onDeleteLocation(location.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete_location_title))
                        }
                    }
                }
                TextButton(onClick = onAddLocation) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Text(stringResource(R.string.add_location))
                }
                TextButton(onClick = onDeleteStore) {
                    Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Text(stringResource(R.string.delete_store), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) } }
    )
}

@Composable
private fun AddStoreDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initialName.isEmpty()) R.string.add_store else R.string.edit_store)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(200) },
                label = { Text(stringResource(R.string.store_chain_name)) },
                singleLine = true
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name.trim()) },
                enabled = name.isNotBlank() && name.length <= 200
            ) {
                Text(stringResource(if (initialName.isEmpty()) R.string.add else R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
