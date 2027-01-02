package de.lau5er.whatsthere.ui.shopping

import de.lau5er.whatsthere.resources.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.lau5er.whatsthere.data.StoreWithLocations
import de.lau5er.whatsthere.ui.AppAlertDialog
import de.lau5er.whatsthere.ui.CategoryPicker
import de.lau5er.whatsthere.ui.NameSuggestions
import de.lau5er.whatsthere.ui.stores.StorePicker
import de.lau5er.whatsthere.ui.submitOnEnter
import de.lau5er.whatsthere.ui.theme.OnTurquoise
import de.lau5er.whatsthere.ui.theme.TextMedium
import de.lau5er.whatsthere.ui.theme.Turquoise
import org.jetbrains.compose.resources.stringResource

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

    fun confirm() {
        quantity?.let { onConfirm(name.trim(), it, selectedStoreId, note, category) }
    }

    AppAlertDialog(
        hasInput = true,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.add_item)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()).submitOnEnter(isValid, ::confirm),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (barcode != null) Text(
                    text = stringResource(Res.string.barcode_value, barcode),
                    color = TextMedium,
                    fontSize = 12.sp
                )
                lookupMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(Res.string.name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (barcode == null) NameSuggestions(name, suggestNames) { name = it }
                QuantityField(quantityText) { quantityText = it }
                NoteField(note) { note = it }
                CategoryPicker(category, { category = it })
                StorePicker(stores = stores, selectedStoreId = selectedStoreId, onStoreSelected = { selectedStoreId = it })
            }
        },
        confirmButton = {
            Button(
                onClick = ::confirm,
                enabled = isValid,
                colors = ButtonDefaults.buttonColors(containerColor = Turquoise, contentColor = OnTurquoise)
            ) { Text(stringResource(Res.string.confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } }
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

    fun confirm() {
        quantity?.let { onConfirm(name.trim(), it, selectedStoreId, note, category) }
    }

    AppAlertDialog(
        hasInput = true,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.edit_item)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()).submitOnEnter(name.isNotBlank() && quantity != null, ::confirm),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(Res.string.name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                QuantityField(quantityText) { quantityText = it }
                NoteField(note) { note = it }
                CategoryPicker(category, { category = it })
                StorePicker(stores = stores, selectedStoreId = selectedStoreId, onStoreSelected = { selectedStoreId = it })
                // Added by name: scan the product later to link its barcode, name and picture.
                TextButton(onClick = onScanBarcode) {
                    Text(stringResource(if (item.barcode == null) Res.string.scan_to_link else Res.string.scan_to_replace))
                }
                TextButton(onClick = onDelete) {
                    Text(stringResource(Res.string.delete), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = ::confirm,
                enabled = name.isNotBlank() && quantity != null,
                colors = ButtonDefaults.buttonColors(containerColor = Turquoise, contentColor = OnTurquoise)
            ) { Text(stringResource(Res.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } }
    )
}

@Composable
private fun QuantityField(value: String, onValueChange: (String) -> Unit) = OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    label = { Text(stringResource(Res.string.quantity)) },
    singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    modifier = Modifier.fillMaxWidth()
)

@Composable
private fun NoteField(value: String, onValueChange: (String) -> Unit) = OutlinedTextField(
    value = value,
    onValueChange = { onValueChange(it.take(MAX_NOTE_LENGTH)) },
    label = { Text(stringResource(Res.string.note_optional)) },
    singleLine = true,
    modifier = Modifier.fillMaxWidth()
)

private const val MAX_NOTE_LENGTH = 200
