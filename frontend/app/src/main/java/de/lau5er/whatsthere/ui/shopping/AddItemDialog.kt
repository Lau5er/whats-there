package de.lau5er.whatsthere.ui.shopping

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
    onConfirm: (name: String, quantity: Int, storeId: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(barcode) { mutableStateOf(suggestedName?.takeIf(String::isNotBlank).orEmpty()) }
    var quantityText by remember { mutableStateOf("1") }
    var selectedStoreId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(barcode, suggestedName) {
        suggestedName?.takeIf(String::isNotBlank)?.let { name = it }
    }
    val quantity = quantityText.toIntOrNull()?.takeIf { it > 0 }
    val isValid = name.isNotBlank() && quantity != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_item)) },
        text = {
            Column {
                if (barcode != null) Text(
                    text = stringResource(R.string.barcode_value, barcode),
                    color = TextMedium,
                    fontSize = 12.sp
                )
                lookupMessage?.let {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                StorePicker(
                    stores = stores,
                    selectedStoreId = selectedStoreId,
                    onStoreSelected = { selectedStoreId = it }
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = quantityText,
                    onValueChange = { quantityText = it },
                    label = { Text(stringResource(R.string.quantity)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { quantity?.let { onConfirm(name.trim(), it, selectedStoreId) } },
                enabled = isValid,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Turquoise,
                    contentColor = OnTurquoise
                )
            ) {
                Text(stringResource(R.string.confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun EditShoppingItemDialog(
    item: ShoppingItem,
    stores: List<StoreWithLocations>,
    onConfirm: (String, Int, String?) -> Unit,
    onDismiss: () -> Unit,
    onScanBarcode: () -> Unit = {}
) {
    var name by remember(item.id) { mutableStateOf(item.name) }
    var quantityText by remember(item.id) { mutableStateOf(item.quantity.toString()) }
    var selectedStoreId by remember(item.id) { mutableStateOf(item.storeId) }
    val quantity = quantityText.toIntOrNull()?.takeIf { it > 0 }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_item)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                StorePicker(
                    stores = stores,
                    selectedStoreId = selectedStoreId,
                    onStoreSelected = { selectedStoreId = it }
                )
                OutlinedTextField(
                    value = quantityText,
                    onValueChange = { quantityText = it },
                    label = { Text(stringResource(R.string.quantity)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                // Added by name: scan the product later to link its barcode, name and picture.
                TextButton(onClick = onScanBarcode) {
                    Text(stringResource(if (item.barcode == null) R.string.scan_to_link else R.string.scan_to_replace))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { quantity?.let { onConfirm(name.trim(), it, selectedStoreId) } },
                enabled = name.isNotBlank() && quantity != null,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Turquoise,
                    contentColor = OnTurquoise
                )
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
