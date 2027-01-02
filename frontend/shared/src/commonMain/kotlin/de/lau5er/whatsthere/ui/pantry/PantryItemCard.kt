package de.lau5er.whatsthere.ui.pantry

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.layout.ContentScale
import de.lau5er.whatsthere.ui.Tag
import de.lau5er.whatsthere.ui.ItemCard
import de.lau5er.whatsthere.resources.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import de.lau5er.whatsthere.ui.AppAlertDialog
import de.lau5er.whatsthere.ui.theme.TextDark
import de.lau5er.whatsthere.ui.theme.TextMedium
import de.lau5er.whatsthere.ui.theme.Turquoise
import org.jetbrains.compose.resources.stringResource

@Composable
fun PantryItemCard(
    item: PantryItem,
    storeName: String? = null,
    onQuantityChange: (Int) -> Unit = {},
    onDelete: () -> Unit = {},
    onAddToShoppingList: () -> Unit = {},
    onEdit: () -> Unit = {},
    onImageClick: () -> Unit = {}
) = ItemCard {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            item.imageUrl?.takeIf { it.isNotBlank() }?.let { url ->
                ProductThumbnail(url, onImageClick)
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(item.name, fontSize = 16.sp, color = TextDark, modifier = Modifier.weight(1f))
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Default.Edit, stringResource(Res.string.edit_item), tint = Turquoise, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    item.brand?.takeIf { it.isNotBlank() }?.let { Tag(it) }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    QuantityStepper(item, onQuantityChange)
                    IconButton(onClick = onAddToShoppingList, modifier = Modifier.padding(start = 8.dp)) {
                        Icon(
                            Icons.Default.ShoppingCart,
                            stringResource(Res.string.add_to_shopping_list),
                            tint = Turquoise,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.padding(start = 8.dp)) {
                        Icon(
                            Icons.Default.Delete,
                            stringResource(Res.string.delete),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
        storeName?.let { Tag(it) }
    }
}

// The product picture, or a note when it cannot be loaded (offline, gone).
@Composable
internal fun ProductThumbnail(url: String, onClick: () -> Unit) {
    var loadFailed by remember(url) { mutableStateOf(false) }
    Box(Modifier.size(60.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        AsyncImage(
            model = ImageRequest.Builder(LocalPlatformContext.current).data(url).crossfade(true).build(),
            contentDescription = stringResource(Res.string.product_image),
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            onError = { loadFailed = true },
            onSuccess = { loadFailed = false }
        )
        if (loadFailed) Text(
            stringResource(Res.string.image_unavailable),
            color = TextMedium,
            fontSize = 9.sp,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun QuantityStepper(item: PantryItem, onQuantityChange: (Int) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    IconButton(onClick = { onQuantityChange(maxOf(0, item.quantity - 1)) }, enabled = item.quantity > 0) {
        Icon(
            Icons.Default.Remove,
            contentDescription = stringResource(Res.string.decrease_quantity),
            tint = if (item.quantity > 0) Turquoise else TextMedium.copy(alpha = 0.4f),
            modifier = Modifier.size(20.dp)
        )
    }
    Spacer(Modifier.width(12.dp))
    Text(
        // "3 / 4": stock and the target the server restocks to.
        text = item.targetQuantity?.let { "${item.quantity} / $it" } ?: "${item.quantity}",
        fontSize = 18.sp,
        fontWeight = FontWeight.Medium,
        color = TextDark,
        modifier = Modifier.width(40.dp).wrapContentWidth()
    )
    Spacer(Modifier.width(12.dp))
    IconButton(onClick = { onQuantityChange(item.quantity + 1) }) {
        Icon(Icons.Default.Add, stringResource(Res.string.increase_quantity), tint = Turquoise, modifier = Modifier.size(20.dp))
    }
}

@Composable
internal fun AddToShoppingListDialog(
    item: PantryItem,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    val initialQuantity = remember(item.id) { item.quantity.coerceAtLeast(1).toString() }
    var quantityValue by remember(item.id) {
        mutableStateOf(TextFieldValue(initialQuantity, selection = TextRange(0, initialQuantity.length)))
    }
    val focusRequester = remember(item.id) { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val quantityText = quantityValue.text
    val quantity = quantityText.toIntOrNull()?.takeIf { it > 0 }

    LaunchedEffect(item.id) {
        focusRequester.requestFocus()
        keyboardController?.show()
    }

    AppAlertDialog(
        hasInput = true,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.add_to_shopping_list)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.how_many_needed, item.name))
                OutlinedTextField(
                    value = quantityValue,
                    onValueChange = { value ->
                        val digits = value.text.filter(Char::isDigit).take(6)
                        quantityValue = value.copy(
                            text = digits,
                            selection = TextRange(
                                value.selection.start.coerceAtMost(digits.length),
                                value.selection.end.coerceAtMost(digits.length)
                            )
                        )
                    },
                    label = { Text(stringResource(Res.string.quantity)) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                    ),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { quantity?.let(onConfirm) },
                enabled = quantity != null
            ) { Text(stringResource(Res.string.add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } }
    )
}
