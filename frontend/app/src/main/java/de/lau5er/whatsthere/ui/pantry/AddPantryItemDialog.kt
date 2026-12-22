package de.lau5er.whatsthere.ui.pantry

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
    barcode: String,
    suggestedName: String?,
    lookupMessage: String? = null,
    suggestedBrand: String? = null,
    suggestedImageUrl: String? = null,
    stores: List<StoreWithLocations> = emptyList(),
    onConfirm: (name: String, quantity: Int, expiryDate: Long?, storeId: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var nameValue by remember(barcode) {
        mutableStateOf(TextFieldValue(suggestedName?.takeIf { it.isNotBlank() }.orEmpty()))
    }
    var quantityValue by remember(barcode) { mutableStateOf(TextFieldValue("0")) }
    var selectedDate by remember { mutableStateOf<LocalDate?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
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
            Column {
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
                Text(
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
                Spacer(modifier = Modifier.height(8.dp))
                // Expiry date picker field
                DatePickerField(
                    selectedDate = selectedDate,
                    onDateClick = { showDatePicker = true }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    quantity?.let {
                        val expiryMillis = selectedDate?.atStartOfDay(ZoneId.systemDefault())?.toInstant()?.toEpochMilli()
                        onConfirm(nameValue.text.trim(), it, expiryMillis, selectedStoreId)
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

    if (showDatePicker) {
        SimpleDatePickerDialog(
            initialDate = selectedDate ?: LocalDate.now(),
            onConfirm = { date ->
                selectedDate = date
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false }
        )
    }
}

@Composable
fun EditPantryItemDialog(
    item: PantryItem,
    stores: List<StoreWithLocations>,
    onConfirm: (String, Int, Long?, String?) -> Unit,
    onDismiss: () -> Unit
) {
    val initialDate = item.expiryDate?.let {
        Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate()
    }
    var nameValue by remember(item.id) { mutableStateOf(TextFieldValue(item.name)) }
    var quantityValue by remember(item.id) { mutableStateOf(TextFieldValue(item.quantity.toString())) }
    var selectedDate by remember(item.id) { mutableStateOf(initialDate) }
    var selectedStoreId by remember(item.id) { mutableStateOf(item.storeId) }
    var showDatePicker by remember { mutableStateOf(false) }
    val quantity = quantityValue.text.toIntOrNull()?.takeIf { it >= 0 }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_pantry_item)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                DatePickerField(
                    selectedDate = selectedDate,
                    onDateClick = { showDatePicker = true }
                )
                if (selectedDate != null) {
                    TextButton(onClick = { selectedDate = null }) {
                        Text(stringResource(R.string.remove_expiry))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    quantity?.let {
                        val expiryMillis = selectedDate?.atStartOfDay(ZoneId.systemDefault())
                            ?.toInstant()?.toEpochMilli()
                        onConfirm(nameValue.text.trim(), it, expiryMillis, selectedStoreId)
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

    if (showDatePicker) {
        SimpleDatePickerDialog(
            initialDate = selectedDate ?: LocalDate.now(),
            onConfirm = { date ->
                selectedDate = date
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false }
        )
    }
}

@Composable
fun DatePickerField(
    selectedDate: LocalDate?,
    onDateClick: () -> Unit
) {
    OutlinedTextField(
        value = selectedDate?.format(DateTimeFormatter.ofPattern("dd.MM.yyyy")) ?: "",
        onValueChange = {},
        label = { Text(stringResource(R.string.expiry_optional)) },
        singleLine = true,
        readOnly = true,
        trailingIcon = {
            IconButton(onClick = onDateClick) {
                Icon(
                    imageVector = Icons.Default.CalendarMonth,
                    contentDescription = stringResource(R.string.select_expiry),
                    tint = Turquoise
                )
            }
        },
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
fun SimpleDatePickerDialog(
    initialDate: LocalDate,
    onConfirm: (LocalDate) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedYear by remember { mutableStateOf(initialDate.year) }
    var selectedMonth by remember { mutableStateOf(initialDate.monthValue - 1) }
    var selectedDay by remember { mutableStateOf(initialDate.dayOfMonth) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.select_expiry)) },
        text = {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    // Day picker
                    NumberPicker(
                        value = selectedDay,
                        range = 1..31,
                        onValueChange = { selectedDay = it }
                    )
                    // Month picker
                    NumberPicker(
                        value = selectedMonth + 1,
                        range = 1..12,
                        onValueChange = { selectedMonth = it - 1 }
                    )
                    // Year picker
                    NumberPicker(
                        value = selectedYear,
                        range = 2024..2035,
                        onValueChange = { selectedYear = it }
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                try {
                    val date = LocalDate.of(selectedYear, selectedMonth + 1, selectedDay)
                    onConfirm(date)
                } catch (e: Exception) {
                    // Invalid date, ignore
                }
            }) {
                Text(stringResource(R.string.ok))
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
fun NumberPicker(
    value: Int,
    range: IntRange,
    onValueChange: (Int) -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = 8.dp)
    ) {
        IconButton(onClick = { onValueChange(value + 1) }, enabled = value < range.last) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowUp,
                contentDescription = stringResource(R.string.increase),
                tint = Turquoise
            )
        }
        Text(
            text = value.toString(),
            fontSize = 24.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
            color = TextDark,
            modifier = Modifier.padding(vertical = 16.dp)
        )
        IconButton(onClick = { onValueChange(value - 1) }, enabled = value > range.first) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = stringResource(R.string.decrease),
                tint = Turquoise
            )
        }
    }
}