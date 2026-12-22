package de.lau5er.whatsthere.ui.pantry

import de.lau5er.whatsthere.data.Locations
import de.lau5er.whatsthere.ui.groupedRows
import de.lau5er.whatsthere.ui.GroupedRow
import de.lau5er.whatsthere.ui.UndoDeleteSnackbars
import de.lau5er.whatsthere.ui.PendingDelete
import androidx.compose.material.icons.filled.QrCodeScanner
import de.lau5er.whatsthere.ui.theme.TurquoiseDark
import de.lau5er.whatsthere.ui.theme.OnTurquoise
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Box
import de.lau5er.whatsthere.R
import androidx.compose.ui.res.stringResource
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.foundation.clickable
import android.util.Log
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.lau5er.whatsthere.ui.theme.*
import de.lau5er.whatsthere.data.StoreWithLocations
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

@Composable
fun SearchField(
    searchQuery: String,
    onQueryChange: (String) -> Unit,
    onClearClick: () -> Unit,
    focusRequester: FocusRequester
) {
    BasicTextField(
        value = searchQuery,
        onValueChange = onQueryChange,
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .padding(end = 8.dp)
            .height(40.dp)
            .border(
                width = 1.dp,
                color = OnTurquoise.copy(alpha = 0.7f),
                shape = RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 12.dp),
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(
            color = OnTurquoise,
            fontSize = 15.sp
        ),
        cursorBrush = SolidColor(OnTurquoise),
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = stringResource(R.string.search_pantry),
                            color = OnTurquoise.copy(alpha = 0.7f),
                            fontSize = 15.sp
                        )
                    }
                    innerTextField()
                }
                if (searchQuery.isNotEmpty()) {
                    IconButton(
                        onClick = onClearClick,
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.clear_search),
                            tint = OnTurquoise,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantryScreen(
    items: List<PantryItem>,
    stores: List<StoreWithLocations> = emptyList(),
    onAddClick: () -> Unit = {},
    onShoppingClick: () -> Unit = {},
    onStoresClick: () -> Unit = {},
    onItemQuantityChange: (PantryItem, Int) -> Unit = { _, _ -> },
    onItemEdit: (PantryItem, String, Int, Int?, String?, String?) -> Unit = { _, _, _, _, _, _ -> },
    onItemDelete: (PantryItem) -> Unit = {},
    onAddToShoppingList: (PantryItem, Int) -> Unit = { _, _ -> },
    isSyncing: Boolean = false,
    onRefresh: () -> Unit = {},
    onFullSync: () -> Unit = {},
    onLogoutClick: () -> Unit = {},
    operationMessages: Flow<String> = emptyFlow(),
    householdName: String? = null,
    households: List<Pair<String, String>> = emptyList(),
    onSelectHousehold: (String) -> Unit = {},
    onHouseholdsClick: () -> Unit = {},
    onHistoryClick: () -> Unit = {},
    onAboutClick: () -> Unit = {},
    onScanBarcode: (PantryItem) -> Unit = {},
    onConsumeClick: () -> Unit = {},
    onShowProduct: (String) -> Unit = {},
    pendingDeletes: Flow<PendingDelete> = emptyFlow(),
    onUndoDelete: (String) -> Unit = {},
    onCommitDelete: (String) -> Unit = {}
) {
    var pantryItems by remember(items) { mutableStateOf(items) }
    var householdMenuExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<PantryItem?>(null) }
    var addingToShoppingList by remember { mutableStateOf<PantryItem?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val searchFocusRequester = remember { FocusRequester() }
    UndoDeleteSnackbars(pendingDeletes, snackbarHostState, onUndoDelete, onCommitDelete)
    LaunchedEffect(operationMessages) {
        operationMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val filteredItems = remember(pantryItems, searchQuery) {
        pantryItems.filter { searchQuery.isBlank() || it.name.contains(searchQuery, ignoreCase = true) }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            val keyboardController = LocalSoftwareKeyboardController.current
            LaunchedEffect(isSearching) {
                if (isSearching) {
                    searchFocusRequester.requestFocus()
                    keyboardController?.show()
                } else {
                    keyboardController?.hide()
                }
            }
            TopAppBar(
                title = {
                    AnimatedContent(
                        targetState = isSearching,
                        transitionSpec = {
                            expandHorizontally(expandFrom = Alignment.End) togetherWith shrinkHorizontally()
                        },
                        label = "SearchTransition"
                    ) { searching ->
                        if (searching) {
                            SearchField(
                                searchQuery = searchQuery,
                                onQueryChange = { searchQuery = it },
                                onClearClick = { searchQuery = "" },
                                focusRequester = searchFocusRequester
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Home,
                                        contentDescription = null,
                                        tint = OnTurquoise,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Box {
                                        Row(
                                            modifier = Modifier.clickable { householdMenuExpanded = true },
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = householdName ?: stringResource(R.string.pantry),
                                                color = OnTurquoise,
                                                fontSize = 18.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1
                                            )
                                            Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(R.string.switch_household), tint = OnTurquoise)
                                        }
                                        DropdownMenu(expanded = householdMenuExpanded, onDismissRequest = { householdMenuExpanded = false }) {
                                            households.forEach { (id, name) ->
                                                DropdownMenuItem(text = { Text(name) }, onClick = {
                                                    householdMenuExpanded = false
                                                    onSelectHousehold(id)
                                                })
                                            }
                                            HorizontalDivider()
                                            DropdownMenuItem(text = { Text(stringResource(R.string.households_and_lists)) }, onClick = {
                                                householdMenuExpanded = false
                                                onHouseholdsClick()
                                            })
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    IconButton(onClick = onConsumeClick) {
                                        Icon(
                                            imageVector = Icons.Default.QrCodeScanner,
                                            contentDescription = stringResource(R.string.consume_by_scan),
                                            tint = OnTurquoise,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                    IconButton(onClick = { isSearching = true }) {
                                        Icon(
                                            imageVector = Icons.Default.Search,
                                            contentDescription = stringResource(R.string.search),
                                            tint = OnTurquoise,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                    IconButton(onClick = onRefresh, enabled = !isSyncing) {
                                        if (isSyncing) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(20.dp),
                                                color = OnTurquoise,
                                                strokeWidth = 2.dp
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.Refresh,
                                                contentDescription = stringResource(R.string.refresh),
                                                tint = OnTurquoise,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                    }
                                    Box {
                                        IconButton(onClick = { menuExpanded = true }) {
                                            Icon(
                                                imageVector = Icons.Default.MoreVert,
                                                contentDescription = stringResource(R.string.more),
                                                tint = OnTurquoise,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = menuExpanded,
                                            onDismissRequest = { menuExpanded = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.full_sync)) },
                                                onClick = {
                                                    menuExpanded = false
                                                    onFullSync()
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.history)) },
                                                onClick = {
                                                    menuExpanded = false
                                                    onHistoryClick()
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.manage_stores)) },
                                                onClick = {
                                                    menuExpanded = false
                                                    onStoresClick()
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.about)) },
                                                onClick = {
                                                    menuExpanded = false
                                                    onAboutClick()
                                                }
                                            )
                                            HorizontalDivider()
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.log_out)) },
                                                onClick = {
                                                    menuExpanded = false
                                                    onLogoutClick()
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                navigationIcon = {
                    if (isSearching) {
                        IconButton(onClick = { isSearching = false; searchQuery = "" }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = OnTurquoise)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Turquoise,
                    titleContentColor = OnTurquoise
                )
            )
        },
        bottomBar = {
            BottomBar(
                onAddClick = onAddClick,
                onShoppingClick = onShoppingClick
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(BackgroundLight),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (householdName == null) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.no_household_hint), color = TextMedium)
                        TextButton(onClick = onHouseholdsClick) { Text(stringResource(R.string.households_and_lists)) }
                    }
                }
            }

            item {
                Header(itemCount = filteredItems.size)
            }

            if (isSearching && searchQuery.isNotEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.search_match, filteredItems.size, pantryItems.size, searchQuery),
                        color = TextMedium,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
            }

            // Grouped by where things are kept (fridge, freezer, cupboard) once any item has a place.
            items(groupedRows(filteredItems, Locations.all, true, PantryItem::id, PantryItem::location), key = { it.key }) { row ->
                if (row is GroupedRow.Header) {
                    Text(
                        stringResource(Locations.label(row.group)),
                        style = MaterialTheme.typography.titleSmall,
                        color = TurquoiseDark,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    return@items
                }
                val item = (row as GroupedRow.Item<PantryItem>).item
                PantryItemCard(
                    item = item,
                    storeName = stores.firstOrNull { it.chain.id == item.storeId }?.chain?.name,
                    onQuantityChange = { newQuantity ->
                        pantryItems = pantryItems.mapIndexed { i, current ->
                            if (current.id == item.id) current.copy(quantity = newQuantity) else current
                        }
                        onItemQuantityChange(item, newQuantity)
                    },
                    onDelete = { onItemDelete(item) },
                    onImageClick = { item.barcode?.let(onShowProduct) },
                    onAddToShoppingList = {
                        addingToShoppingList = item
                    },
                    onEdit = { editingItem = item }
                )
            }
        }
    }

    editingItem?.let { item ->
        EditPantryItemDialog(
            item = item,
            stores = stores,
            onDismiss = { editingItem = null },
            onConfirm = { name, quantity, target, storeId, location ->
                onItemEdit(item, name, quantity, target, storeId, location)
                editingItem = null
            },
            onScanBarcode = {
                editingItem = null
                onScanBarcode(item)
            }
        )
    }

    addingToShoppingList?.let { item ->
        AddToShoppingListDialog(
            item = item,
            onDismiss = { addingToShoppingList = null },
            onConfirm = { quantity ->
                onAddToShoppingList(item, quantity)
                addingToShoppingList = null
            }
        )
    }

}

@Composable
fun Header(itemCount: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        Column {
            Text(
                text = stringResource(R.string.pantry_items),
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = TextDark
            )
        }
        Text(
            text = pluralStringResource(R.plurals.items_count, itemCount, itemCount),
            color = TextMedium,
            fontSize = 14.sp,
            fontWeight = FontWeight.Normal
        )
    }
}

@Composable
fun PantryItemCard(
    item: PantryItem,
    storeName: String? = null,
    onQuantityChange: (Int) -> Unit = {},
    onDelete: () -> Unit = {},
    onAddToShoppingList: () -> Unit = {},
    onEdit: () -> Unit = {},
    onImageClick: () -> Unit = {}
) {
    Card(
        modifier = Modifier
            .fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Product image
                val imageUrl = item.imageUrl
                if (imageUrl != null && imageUrl.isNotBlank()) {
                    var imageLoadFailed by remember(imageUrl) { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onImageClick),
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(imageUrl)
                                .crossfade(true)
                                .build(),
                            contentDescription = stringResource(R.string.product_image),
                            modifier = Modifier.fillMaxSize(),
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            onError = { state ->
                                imageLoadFailed = true
                                val imageHost = runCatching { java.net.URI(imageUrl).host }
                                    .getOrNull() ?: "invalid URL"
                                Log.w(
                                    PANTRY_IMAGE_LOG_TAG,
                                    "Image load failed for item ${item.id} at $imageHost",
                                    state.result.throwable
                                )
                            },
                            onSuccess = { state ->
                                imageLoadFailed = false
                                Log.d(
                                    PANTRY_IMAGE_LOG_TAG,
                                    "Image loaded for item ${item.id} (${state.result.image.width}x${state.result.image.height})"
                                )
                            }
                        )
                        if (imageLoadFailed) {
                            Text(
                                text = stringResource(R.string.image_unavailable),
                                color = TextMedium,
                                fontSize = 9.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = item.name,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Normal,
                            color = TextDark,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onEdit) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = stringResource(R.string.edit_item),
                                tint = Turquoise,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))
                        val brand = item.brand
                        if (brand != null && brand.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = TurquoiseLight
                            ) {
                                Text(
                                    text = item.brand,
                                    color = TurquoiseDark,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                    // Quantity stepper
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { onQuantityChange(maxOf(0, item.quantity - 1)) },
                            enabled = item.quantity > 0
                        ) {
                            Icon(
                                imageVector = Icons.Default.Remove,
                                contentDescription = stringResource(R.string.decrease_quantity),
                                tint = if (item.quantity > 0) Turquoise else TextMedium.copy(alpha = 0.4f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            // "3 / 4": stock and the target the server restocks to.
                            text = item.targetQuantity?.let { "${item.quantity} / $it" } ?: "${item.quantity}",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium,
                            color = TextDark,
                            modifier = Modifier.width(40.dp).wrapContentWidth()
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        IconButton(
                            onClick = { onQuantityChange(item.quantity + 1) }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = stringResource(R.string.increase_quantity),
                                tint = Turquoise,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    // Add to shopping list button
                    IconButton(
                        onClick = onAddToShoppingList,
                        modifier = Modifier.padding(start = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ShoppingCart,
                            contentDescription = stringResource(R.string.add_to_shopping_list),
                            tint = Turquoise,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    // Delete button
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.padding(start = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = stringResource(R.string.delete),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    }
                }
            }
            if (storeName != null) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = TurquoiseLight
                ) {
                    Text(
                        text = storeName,
                        color = TurquoiseDark,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

private const val PANTRY_IMAGE_LOG_TAG = "PantryProductImage"

@Composable
private fun AddToShoppingListDialog(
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_to_shopping_list)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.how_many_needed, item.name))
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
                    label = { Text(stringResource(R.string.quantity)) },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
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
            ) { Text(stringResource(R.string.add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
fun BottomBar(
    onAddClick: () -> Unit = {},
    onShoppingClick: () -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceWhite)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Button(
            onClick = onAddClick,
            modifier = Modifier.weight(1f).height(48.dp),
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(
                containerColor = Turquoise,
                contentColor = OnTurquoise
            ),
            contentPadding = PaddingValues(horizontal = 8.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.add), fontSize = 16.sp, fontWeight = FontWeight.Medium)
        }

        OutlinedButton(
            onClick = onShoppingClick,
            modifier = Modifier.weight(1f).height(48.dp),
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, Turquoise),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Turquoise),
            contentPadding = PaddingValues(horizontal = 8.dp)
        ) {
            Icon(Icons.Default.ShoppingCart, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(stringResource(R.string.shopping), fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
}