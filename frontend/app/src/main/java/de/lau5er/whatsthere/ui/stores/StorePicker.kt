package de.lau5er.whatsthere.ui.stores

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.lau5er.whatsthere.data.StoreWithLocations

@Composable
fun StorePicker(
    stores: List<StoreWithLocations>,
    selectedStoreId: String?,
    onStoreSelected: (String?) -> Unit,
    modifier: Modifier = Modifier,
    emptySelectionLabel: String = "Any store"
) {
    var expanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val selectedStore = stores.firstOrNull { it.chain.id == selectedStoreId }
    val selectedName = selectedStore?.let { store ->
        val locationLabel = if (store.locations.size == 1) "location" else "locations"
        "${store.chain.name} · ${store.locations.size} $locationLabel"
    }

    Box(modifier = modifier) {
        OutlinedButton(
            onClick = {
                searchQuery = ""
                expanded = true
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(selectedName ?: emptySelectionLabel)
        }
    }

    if (expanded) {
        val matchingStores = stores.filter { store ->
            store.chain.name.contains(searchQuery, ignoreCase = true) ||
                store.locations.any { it.name.contains(searchQuery, ignoreCase = true) }
        }
        AlertDialog(
            onDismissRequest = {
                expanded = false
                searchQuery = ""
            },
            title = { Text("Select store") },
            text = {
                Column {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = { Text("Search stores or locations") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)
                    ) {
                        item {
                            DropdownMenuItem(
                                text = { Text(emptySelectionLabel) },
                                onClick = {
                                    expanded = false
                                    searchQuery = ""
                                    onStoreSelected(null)
                                }
                            )
                        }
                        items(matchingStores, key = { it.chain.id }) { store ->
                            DropdownMenuItem(
                                text = {
                                    val locationLabel = if (store.locations.size == 1) "location" else "locations"
                                    Text("${store.chain.name} · ${store.locations.size} $locationLabel")
                                },
                                onClick = {
                                    expanded = false
                                    searchQuery = ""
                                    onStoreSelected(store.chain.id)
                                }
                            )
                        }
                        if (matchingStores.isEmpty()) {
                            item {
                                Text(
                                    "No stores found",
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    expanded = false
                    searchQuery = ""
                }) {
                    Text("Cancel")
                }
            }
        )
    }
}
