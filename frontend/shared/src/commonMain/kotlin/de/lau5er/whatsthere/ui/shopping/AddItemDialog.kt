package de.lau5er.whatsthere.ui.shopping

import de.lau5er.whatsthere.ui.NameSuggestions
import de.lau5er.whatsthere.ui.CategoryPicker
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import de.lau5er.whatsthere.ui.theme.OnTurquoise
import de.lau5er.whatsthere.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.lau5er.whatsthere.data.StoreWithLocations
import de.lau5er.whatsthere.ui.stores.StorePicker
import de.lau5er.whatsthere.ui.theme.Turquoise
import de.lau5er.whatsthere.ui.theme.TextMedium

@Composable
fun AddItemDialog(
    barcode: String?, // null = entered by hand
    suggestedName: String?,
    lookupMessage: String? = null,
    stores: List<StoreWithLocations> = emptyList(),
    suggestedCategory: String? = null,
    suggestNames: suspend (String) -> List<String> = { emptyList() },
    onConfirm: (name: String, quantity: Int, storeId: String?, note: String?, category: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(barcode) { mutableStateOf(suggestedName?.takeIf(String::isNotBlank).orEmpty()) }
    var quantityText by remember { mutableStateOf("1") }
    var selectedStoreId by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf("") }
    var category by remember(barcode, suggestedCategory) { mutableStateOf(suggestedCategory) }
    LaunchedEffect(barcode, suggestedName) {
        suggestedName?.takeIf(String::isNotBlank)?.let { name = it }
    }
    val quantity = quantityText.toIntOrNull()?.takeIf { it > 0 }
    val isValid = name.isNotBlank() && quantity != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_item)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (barcode != null) Text(
                    text = stringResource(R.string.barcode_value, barcode),
                    color = TextMedium,
                    fontSize = 12.sp
                )
                lookupMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (barcode == null) NameSuggestions(name, suggestNames) { name = it }
                OutlinedTextField(
                    value = quantityText,
                    onValueChange = { quantityText = it },
                    label = { Text(stringResource(R.string.quantity)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(200) },
                    label = { Text(stringResource(R.string.note_optional)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                CategoryPicker(category, { category = it })
                StorePicker(stores = stores, selectedStoreId = selectedStoreId, onStoreSelected = { selectedStoreId = it })
            }
        },
        confirmButton = {
            Button(
                onClick = { quantity?.let { onConfirm(name.trim(), it, selectedStoreId, note, category) } },
                enabled = isValid,
                colors = ButtonDefaults.buttonColors(containerColor = Turquoise, contentColor = OnTurquoise)
            ) { Text(stringResource(R.string.confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
fun EditShoppingItemDialog(
    item: ShoppingItem,
    stores: List<StoreWithLocations>,
    onConfirm: (name: String, quantity: Int, storeId: String?, note: String?, category: String?) -> Unit,
    onDismiss: () -> Unit,
    onScanBarcode: () -> Unit = {},
    onDelete: () -> Unit = {}
) {
    var name by remember(item.id) { mutableStateOf(item.name) }
    var quantityText by remember(item.id) { mutableStateOf(item.quantity.toString()) }
    var selectedStoreId by remember(item.id) { mutableStateOf(item.storeId) }
    var note by remember(item.id) { mutableStateOf(item.note.orEmpty()) }
    var category by remember(item.id) { mutableStateOf(item.category) }
    val quantity = quantityText.toIntOrNull()?.takeIf { it > 0 }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_item)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = quantityText,
                    onValueChange = { quantityText = it },
                    label = { Text(stringResource(R.string.quantity)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(200) },
                    label = { Text(stringResource(R.string.note_optional)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                CategoryPicker(category, { category = it })
                StorePicker(stores = stores, selectedStoreId = selectedStoreId, onStoreSelected = { selectedStoreId = it })
                // Added by name: scan the product later to link its barcode, name and picture.
                TextButton(onClick = onScanBarcode) {
                    Text(stringResource(if (item.barcode == null) R.string.scan_to_link else R.string.scan_to_replace))
                }
                TextButton(onClick = onDelete) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { quantity?.let { onConfirm(name.trim(), it, selectedStoreId, note, category) } },
                enabled = name.isNotBlank() && quantity != null,
                colors = ButtonDefaults.buttonColors(containerColor = Turquoise, contentColor = OnTurquoise)
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
