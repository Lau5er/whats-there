package de.lau5er.whatsthere.ui.pantry

import androidx.compose.ui.layout.ContentScale
import org.jetbrains.compose.resources.StringResource
import androidx.compose.runtime.Stable
import de.lau5er.whatsthere.resources.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import de.lau5er.whatsthere.data.StoreWithLocations
import de.lau5er.whatsthere.ui.AppAlertDialog
import de.lau5er.whatsthere.ui.LocationPicker
import de.lau5er.whatsthere.ui.NameSuggestions
import de.lau5er.whatsthere.ui.pantry.PantryItem
import de.lau5er.whatsthere.ui.stores.StorePicker
import de.lau5er.whatsthere.ui.submitOnEnter
import de.lau5er.whatsthere.ui.theme.OnTurquoise
import de.lau5er.whatsthere.ui.theme.TextMedium
import de.lau5er.whatsthere.ui.theme.Turquoise
import org.jetbrains.compose.resources.stringResource

// What the add and edit dialogs hold while typing.
@Stable
private class PantryItemForm(name: String, quantity: String, target: String, storeId: String?, location: String?, group: String = "") {
    var name by mutableStateOf(TextFieldValue(name))
    var quantity by mutableStateOf(TextFieldValue(quantity))
    var target by mutableStateOf(target)
    var storeId by mutableStateOf(storeId)
    var location by mutableStateOf(location)
    var group by mutableStateOf(group)

    private val quantityValue get() = quantity.text.toIntOrNull()?.takeIf { it >= 0 }
    val isValid get() = name.text.isNotBlank() && quantityValue != null

    fun confirm(onConfirm: (String, Int, Int?, String?, String?, String?) -> Unit) {
        val targetValue = target.toIntOrNull()?.takeIf { it > 0 }
        quantityValue?.let { onConfirm(name.text.trim(), it, targetValue, storeId, location, group.trim().ifEmpty { null }) }
    }
}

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
    suggestGroups: suspend (String) -> List<String> = { emptyList() },
    onConfirm: (name: String, quantity: Int, targetQuantity: Int?, storeId: String?, location: String?, groupName: String?) -> Unit,
    onDismiss: () -> Unit
) {
    // Quantity 1: you are holding it.
    val form = remember(barcode) { PantryItemForm(suggestedName?.takeIf { it.isNotBlank() }.orEmpty(), "1", "", null, suggestedLocation) }
    LaunchedEffect(barcode, suggestedName) {
        suggestedName?.takeIf { it.isNotBlank() }?.let { form.name = form.name.copy(text = it) }
    }
    LaunchedEffect(suggestedLocation) { form.location = suggestedLocation }
    PantryItemDialog(Res.string.add_to_pantry, Res.string.confirm, form, stores, suggestGroups, { form.confirm(onConfirm) }, onDismiss) {
        ProductPreview(suggestedImageUrl, suggestedBrand, barcode, lookupMessage)
        if (barcode == null) PantryNameField(form) { NameSuggestions(form.name.text, suggestNames) { form.name = TextFieldValue(it) } }
        else PantryNameField(form)
    }
}

@Composable
fun EditPantryItemDialog(
    item: PantryItem,
    stores: List<StoreWithLocations>,
    onConfirm: (String, Int, Int?, String?, String?, String?) -> Unit,
    onDismiss: () -> Unit,
    onScanBarcode: () -> Unit = {},
    photos: ItemPhotoActions = ItemPhotoActions(),
    suggestGroups: suspend (String) -> List<String> = { emptyList() }
) {
    val form = remember(item.id) {
        PantryItemForm(item.name, item.quantity.toString(), item.targetQuantity?.toString().orEmpty(), item.storeId, item.location,
            item.groupName.orEmpty())
    }
    PantryItemDialog(
        Res.string.edit_pantry_item, Res.string.save, form, stores, suggestGroups, { form.confirm(onConfirm) }, onDismiss,
        footer = {
            TextButton(onClick = onScanBarcode) {
                Text(stringResource(if (item.barcode == null) Res.string.scan_to_link else Res.string.scan_to_replace))
            }
        }
    ) {
        ItemPhotoSection(item, photos)
        PantryNameField(form)
    }
}

// The fields both dialogs share, below [header] (what is known about the product, the name).
@Composable
private fun PantryItemDialog(
    title: StringResource,
    confirmLabel: StringResource,
    form: PantryItemForm,
    stores: List<StoreWithLocations>,
    suggestGroups: suspend (String) -> List<String>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    footer: @Composable () -> Unit = {},
    header: @Composable () -> Unit
) = AppAlertDialog(
    hasInput = true,
    onDismissRequest = onDismiss,
    title = { Text(stringResource(title)) },
    text = {
        Column(
            Modifier.verticalScroll(rememberScrollState()).submitOnEnter(form.isValid, onConfirm),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            header()
            StorePicker(stores = stores, selectedStoreId = form.storeId, onStoreSelected = { form.storeId = it })
            SelectAllTextField(form.quantity, { form.quantity = it }, stringResource(Res.string.quantity), KeyboardType.Number)
            TargetQuantityField(form.target) { form.target = it }
            GroupField(form.group, { form.group = it }, suggestGroups)
            LocationPicker(form.location, { form.location = it })
            footer()
        }
    },
    confirmButton = {
        Button(
            onClick = onConfirm,
            enabled = form.isValid,
            colors = ButtonDefaults.buttonColors(containerColor = Turquoise, contentColor = OnTurquoise)
        ) { Text(stringResource(confirmLabel)) }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } }
)

@Composable
private fun PantryNameField(form: PantryItemForm, below: @Composable () -> Unit = {}) {
    SelectAllTextField(form.name, { form.name = it }, stringResource(Res.string.name))
    below()
}

// What the scan found: picture, brand, code, or why nothing was found.
@Composable
private fun ProductPreview(imageUrl: String?, brand: String?, barcode: String?, lookupMessage: String?) {
    if (!imageUrl.isNullOrBlank()) {
        AsyncImage(
            model = ImageRequest.Builder(LocalPlatformContext.current).data(imageUrl).crossfade(true).build(),
            contentDescription = stringResource(Res.string.product_image),
            modifier = Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Crop
        )
    }
    if (!brand.isNullOrBlank()) {
        Text(stringResource(Res.string.brand_value, brand), color = TextMedium, fontSize = 12.sp, modifier = Modifier.fillMaxWidth())
    }
    if (barcode != null) Text(stringResource(Res.string.barcode_value, barcode), color = TextMedium, fontSize = 12.sp)
    lookupMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
}

// A text field that selects its content when focused, so a suggestion or default is replaced by typing.
@Composable
private fun SelectAllTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    label: String,
    keyboardType: KeyboardType = KeyboardType.Text
) = OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    label = { Text(label) },
    singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
    modifier = Modifier.fillMaxWidth().onFocusChanged {
        if (it.isFocused) onValueChange(value.copy(selection = TextRange(0, value.text.length)))
    }
)

// Optional: the product this is another brand of; their stock counts together.
@Composable
private fun GroupField(value: String, onValueChange: (String) -> Unit, suggest: suspend (String) -> List<String>) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(stringResource(Res.string.alternative_to)) },
        supportingText = { Text(stringResource(Res.string.alternative_to_hint)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    NameSuggestions(value, suggest, onValueChange)
}

// Optional target quantity: below it, the server puts the shortfall on the shopping list.
@Composable
private fun TargetQuantityField(value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { text -> onValueChange(text.filter(Char::isDigit).take(4)) },
        label = { Text(stringResource(Res.string.target_quantity)) },
        supportingText = { Text(stringResource(Res.string.target_quantity_hint)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth()
    )
}
