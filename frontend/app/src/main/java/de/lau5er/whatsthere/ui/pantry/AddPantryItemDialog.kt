package de.lau5er.whatsthere.ui.pantry

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import de.lau5er.whatsthere.ui.LocationPicker
import de.lau5er.whatsthere.ui.NameSuggestions
import de.lau5er.whatsthere.ui.theme.OnTurquoise
import de.lau5er.whatsthere.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.lau5er.whatsthere.ui.theme.Turquoise
import de.lau5er.whatsthere.ui.theme.TextMedium
import de.lau5er.whatsthere.ui.theme.TextDark
import de.lau5er.whatsthere.ui.theme.SurfaceWhite
import de.lau5er.whatsthere.data.StoreWithLocations
import de.lau5er.whatsthere.ui.stores.StorePicker
import de.lau5er.whatsthere.ui.pantry.PantryItem
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade


@Composable
fun AddPantryItemDialog(
    barcode: String?, // null = entered by hand
    suggestedName: String?,
    lookupMessage: String? = null,
    suggestedBrand: String? = null,
    suggestedImageUrl: String? = null,
    stores: List<StoreWithLocations> = emptyList(),
    suggestNames: suspend (String) -> List<String> = { emptyList() },
    suggestedLocation: String? = null,
    onConfirm: (name: String, quantity: Int, targetQuantity: Int?, storeId: String?, location: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var nameValue by remember(barcode) {
        mutableStateOf(TextFieldValue(suggestedName?.takeIf { it.isNotBlank() }.orEmpty()))
    }
    var quantityValue by remember(barcode) { mutableStateOf(TextFieldValue("0")) }
    var targetText by remember(barcode) { mutableStateOf("") }
    var location by remember(barcode, suggestedLocation) { mutableStateOf(suggestedLocation) }
    var selectedStoreId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(barcode, suggestedName) {
        suggestedName?.takeIf { it.isNotBlank() }?.let { nameValue = nameValue.copy(text = it) }
    }
    val name = nameValue.text
    val quantityText = quantityValue.text
    val quantity = quantityText.toIntOrNull()?.takeIf { it >= 0 }
    val isValid = name.isNotBlank() && quantity != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_to_pantry)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                // Product info preview
                if (suggestedImageUrl != null && suggestedImageUrl.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(suggestedImageUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = stringResource(R.string.product_image),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .clip(RoundedCornerShape(8.dp)),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
                if (suggestedBrand != null && suggestedBrand.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.brand_value, suggestedBrand),
                        color = TextMedium,
                        fontSize = 12.sp,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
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
                    value = nameValue,
                    onValueChange = { nameValue = it },
                    label = { Text(stringResource(R.string.name)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused) {
                                nameValue = nameValue.copy(
                                    selection = TextRange(0, nameValue.text.length)
                                )
                            }
                        }
                )
                if (barcode == null) NameSuggestions(nameValue.text, suggestNames) { nameValue = TextFieldValue(it) }
                Spacer(modifier = Modifier.height(8.dp))
                StorePicker(
                    stores = stores,
                    selectedStoreId = selectedStoreId,
                    onStoreSelected = { selectedStoreId = it }
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = quantityValue,
                    onValueChange = { quantityValue = it },
                    label = { Text(stringResource(R.string.quantity)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused) {
                                quantityValue = quantityValue.copy(
                                    selection = TextRange(0, quantityValue.text.length)
                                )
                            }
                        }
                )
                TargetQuantityField(targetText) { targetText = it }
                LocationPicker(location, { location = it })
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    quantity?.let {
                        onConfirm(nameValue.text.trim(), it, targetText.toIntOrNull()?.takeIf { t -> t > 0 }, selectedStoreId, location)
                    }
                },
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
fun EditPantryItemDialog(
    item: PantryItem,
    stores: List<StoreWithLocations>,
    onConfirm: (String, Int, Int?, String?, String?) -> Unit,
    onDismiss: () -> Unit,
    onScanBarcode: () -> Unit = {}
) {
    var nameValue by remember(item.id) { mutableStateOf(TextFieldValue(item.name)) }
    var quantityValue by remember(item.id) { mutableStateOf(TextFieldValue(item.quantity.toString())) }
    var targetText by remember(item.id) { mutableStateOf(item.targetQuantity?.toString().orEmpty()) }
    var selectedStoreId by remember(item.id) { mutableStateOf(item.storeId) }
    var location by remember(item.id) { mutableStateOf(item.location) }
    val quantity = quantityValue.text.toIntOrNull()?.takeIf { it >= 0 }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_pantry_item)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = nameValue,
                    onValueChange = { nameValue = it },
                    label = { Text(stringResource(R.string.name)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused) {
                                nameValue = nameValue.copy(
                                    selection = TextRange(0, nameValue.text.length)
                                )
                            }
                        }
                )
                StorePicker(
                    stores = stores,
                    selectedStoreId = selectedStoreId,
                    onStoreSelected = { selectedStoreId = it }
                )
                OutlinedTextField(
                    value = quantityValue,
                    onValueChange = { quantityValue = it },
                    label = { Text(stringResource(R.string.quantity)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused) {
                                quantityValue = quantityValue.copy(
                                    selection = TextRange(0, quantityValue.text.length)
                                )
                            }
                        }
                )
                TargetQuantityField(targetText) { targetText = it }
                LocationPicker(location, { location = it })
                TextButton(onClick = onScanBarcode) {
                    Text(stringResource(if (item.barcode == null) R.string.scan_to_link else R.string.scan_to_replace))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    quantity?.let {
                        onConfirm(nameValue.text.trim(), it, targetText.toIntOrNull()?.takeIf { t -> t > 0 }, selectedStoreId, location)
                    }
                },
                enabled = nameValue.text.isNotBlank() && quantity != null,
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

// Optional target quantity: below it, the server puts the shortfall on the shopping list.
@Composable
private fun TargetQuantityField(value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { text -> onValueChange(text.filter(Char::isDigit).take(4)) },
        label = { Text(stringResource(R.string.target_quantity)) },
        supportingText = { Text(stringResource(R.string.target_quantity_hint)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth()
    )
}
