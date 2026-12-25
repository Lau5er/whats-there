package de.lau5er.whatsthere.ui.shopping

import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.SwipeToDismissBox
import android.content.Intent
import de.lau5er.whatsthere.ui.groupedRows
import de.lau5er.whatsthere.ui.GroupedRow
import de.lau5er.whatsthere.ui.UndoDeleteSnackbars
import de.lau5er.whatsthere.ui.PendingDelete
import androidx.compose.ui.text.font.FontStyle
import de.lau5er.whatsthere.data.Categories
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import de.lau5er.whatsthere.ui.theme.TextMedium
import de.lau5er.whatsthere.ui.theme.TextDark
import de.lau5er.whatsthere.ui.theme.TurquoiseLight
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Card
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.lazy.rememberLazyListState
import de.lau5er.whatsthere.ui.theme.OnTurquoise
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Box
import de.lau5er.whatsthere.R
import androidx.compose.ui.res.stringResource
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.foundation.clickable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.animation.ExperimentalAnimationApi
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
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.lau5er.whatsthere.ui.theme.*
import de.lau5er.whatsthere.data.StoreWithLocations
import de.lau5er.whatsthere.ui.stores.StorePicker
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

data class ShoppingItem(
    val name: String,
    val quantity: Int,
    val isBought: Boolean = false,
    val id: String = java.util.UUID.randomUUID().toString(),
    val barcode: String? = null,
    val storeId: String? = null,
    val isGeneric: Boolean = true,
    val imageUrl: String? = null,
    val note: String? = null,
    val category: String? = null,
    val createdByUserId: String? = null,
    val isRestock: Boolean = false
)

// After ticking item [id] (items = state before the tick): if everything above it is ticked, the
// index of the last item of the ticked block from the top (ticking 3, 2, then 1 scrolls to 3); else null.
internal fun autoScrollTarget(items: List<ShoppingItem>, id: String): Int? {
    val index = items.indexOfFirst { it.id == id }
    if (index < 0 || !items.take(index).all(ShoppingItem::isBought)) return null
    val nextOpen = (index + 1 until items.size).firstOrNull { !items[it].isBought } ?: items.size
    return nextOpen - 1
}

internal fun filterShoppingItems(
    items: List<ShoppingItem>,
    searchQuery: String,
    storeId: String?
): List<ShoppingItem> = items.filter { item ->
    (searchQuery.isBlank() || item.name.contains(searchQuery, ignoreCase = true)) &&
        (storeId == null || item.isGeneric || item.storeId == storeId)
}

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
                            text = stringResource(R.string.search_items),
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
fun ShoppingListScreen(
    items: List<ShoppingItem>,
    stores: List<StoreWithLocations> = emptyList(),
    onAddClick: () -> Unit = {},
    onPantryClick: () -> Unit = {},
    onStoresClick: () -> Unit = {},
    onItemBoughtChange: (ShoppingItem, Boolean) -> Unit = { _, _ -> },
    onAddBoughtItemToPantry: (ShoppingItem) -> Unit = {},
    onFinishShopping: () -> Unit = {},
    transferMessages: Flow<String> = emptyFlow(),
    onItemEdit: (ShoppingItem, String, Int, String?, String?, String?) -> Unit = { _, _, _, _, _, _ -> },
    onItemDelete: (ShoppingItem) -> Unit = {},
    onShowProduct: (String) -> Unit = {},
    pendingDeletes: Flow<PendingDelete> = emptyFlow(),
    onUndoDelete: (String) -> Unit = {},
    onCommitDelete: (String) -> Unit = {},
    selectedStoreId: String? = null,
    onStoreFilterChange: (String?) -> Unit = {},
    isSyncing: Boolean = false,
    onRefresh: () -> Unit = {},
    onFullSync: () -> Unit = {},
    onLogoutClick: () -> Unit = {},
    listName: String? = null,
    lists: List<Pair<String, String>> = emptyList(),
    onSelectList: (String) -> Unit = {},
    onHouseholdsClick: () -> Unit = {},
    onHistoryClick: () -> Unit = {},
    onAboutClick: () -> Unit = {},
    isSmartOrdered: Boolean = false,
    showInviteHint: Boolean = false,
    onInviteFamily: () -> Unit = {},
    onDismissInviteHint: () -> Unit = {},
    onScanBarcode: (ShoppingItem) -> Unit = {}
) {
    var shoppingItems by remember(items) { mutableStateOf(items) }
    val context = LocalContext.current
    var listMenuExpanded by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scrollScope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showFinishShoppingConfirmation by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<ShoppingItem?>(null) }
    val searchFocusRequester = remember { FocusRequester() }
    val snackbarHostState = remember { SnackbarHostState() }
    UndoDeleteSnackbars(pendingDeletes, snackbarHostState, onUndoDelete, onCommitDelete)
    LaunchedEffect(transferMessages) {
        transferMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val filteredItems = remember(shoppingItems, searchQuery, selectedStoreId) {
        filterShoppingItems(shoppingItems, searchQuery, selectedStoreId)
    }
    val boughtItemCount = shoppingItems.count { it.isBought }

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
                                        imageVector = Icons.Default.ShoppingCart,
                                        contentDescription = null,
                                        tint = OnTurquoise,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Box {
                                        Row(
                                            modifier = Modifier.clickable { listMenuExpanded = true },
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = listName ?: stringResource(R.string.shopping_list),
                                                color = OnTurquoise,
                                                fontSize = 18.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1
                                            )
                                            Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(R.string.switch_list), tint = OnTurquoise)
                                        }
                                        DropdownMenu(expanded = listMenuExpanded, onDismissRequest = { listMenuExpanded = false }) {
                                            lists.forEach { (id, name) ->
                                                DropdownMenuItem(text = { Text(name) }, onClick = {
                                                    listMenuExpanded = false
                                                    onSelectList(id)
                                                })
                                            }
                                            HorizontalDivider()
                                            DropdownMenuItem(text = { Text(stringResource(R.string.manage_lists)) }, onClick = {
                                                listMenuExpanded = false
                                                onHouseholdsClick()
                                            })
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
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
                                                text = { Text(stringResource(R.string.households_and_lists)) },
                                                onClick = {
                                                    menuExpanded = false
                                                    onHouseholdsClick()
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
                                            HorizontalDivider()
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.finish_shopping_count, boughtItemCount)) },
                                                enabled = boughtItemCount > 0,
                                                onClick = {
                                                    menuExpanded = false
                                                    showFinishShoppingConfirmation = true
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.share_list)) },
                                                enabled = shoppingItems.any { !it.isBought },
                                                onClick = {
                                                    menuExpanded = false
                                                    val text = shareText(listName ?: context.getString(R.string.shopping_list), shoppingItems) {
                                                        context.getString(Categories.header(it))
                                                    }
                                                    context.startActivity(Intent.createChooser(
                                                        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null
                                                    ))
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
                onPantryClick = onPantryClick
            )
        }
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(BackgroundLight),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StorePicker(
                        stores = stores,
                        selectedStoreId = selectedStoreId,
                        onStoreSelected = onStoreFilterChange,
                        emptySelectionLabel = stringResource(R.string.all_stores)
                    )
                    if (selectedStoreId != null) {
                        val selectedStore = stores.firstOrNull { it.chain.id == selectedStoreId }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.showing_store_items, selectedStore?.chain?.name.orEmpty()),
                                color = TurquoiseDark,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { onStoreFilterChange(null) }) {
                                Text(stringResource(R.string.clear))
                            }
                        }
                    } else {
                        FilterBadge(storeSpecificCount = filteredItems.count { it.storeId != null })
                    }
                }
            }

            if (showInviteHint) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = TurquoiseLight),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(stringResource(R.string.invite_hint_title), fontWeight = FontWeight.Bold, color = TextDark)
                            Text(stringResource(R.string.invite_hint_text), color = TextMedium, fontSize = 14.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = onInviteFamily) { Text(stringResource(R.string.invite)) }
                                TextButton(onClick = onDismissInviteHint) { Text(stringResource(R.string.later)) }
                            }
                        }
                    }
                }
            }

            if (listName == null) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.no_list_hint), color = TextMedium)
                        TextButton(onClick = onHouseholdsClick) { Text(stringResource(R.string.households_and_lists)) }
                    }
                }
            }

            item {
                Header(itemCount = filteredItems.size)
            }

            if (isSmartOrdered) {
                item {
                    Text(stringResource(R.string.smart_order_active), color = TurquoiseDark, fontSize = 12.sp)
                }
            }

            if (isSearching && searchQuery.isNotEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.search_match, filteredItems.size, shoppingItems.size, searchQuery),
                        color = TextMedium,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
            }

            // Grouped by store aisle unless the store's learned order applies.
            val rows = shoppingRows(filteredItems, grouped = !isSmartOrdered)
            val displayed = rows.filterIsInstance<GroupedRow.Item<ShoppingItem>>().map { it.item }
            items(rows, key = { it.key }) { row ->
                if (row is GroupedRow.Header) {
                    Text(
                        stringResource(Categories.header(row.group)),
                        style = MaterialTheme.typography.titleSmall,
                        color = TurquoiseDark,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    return@items
                }
                val item = (row as GroupedRow.Item<ShoppingItem>).item
                // Swipe left to delete; the item can be brought back with "Undo".
                // Plain remember, not saved: an item brought back by "Undo" starts unswiped.
                val swipe = remember(item.id) { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, positionalThreshold = { it * 0.4f }) }
                SwipeToDismissBox(
                    state = swipe,
                    enableDismissFromStartToEnd = false,
                    onDismiss = { if (it == SwipeToDismissBoxValue.EndToStart) onItemDelete(item) },
                    backgroundContent = {
                        Box(
                            Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.errorContainer)
                                .padding(horizontal = 20.dp),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            Icon(Icons.Default.Delete, stringResource(R.string.delete), tint = MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
                ) {
                ShoppingItemCard(
                    item = item,
                    storeName = stores.firstOrNull { it.chain.id == item.storeId }?.chain?.name,
                    onImageClick = { item.barcode?.let(onShowProduct) },
                    onBoughtChange = { checked ->
                        // Ticking off top to bottom keeps the next open items in view.
                        if (checked) autoScrollTarget(displayed, item.id)?.let { index ->
                            val headerItems = listState.layoutInfo.totalItemsCount - rows.size
                            val target = displayed[index].id
                            scrollScope.launch { listState.animateScrollToItem(headerItems + rows.indexOfFirst { it.key == target }) }
                        }
                        shoppingItems = shoppingItems.mapIndexed { i, current ->
                            if (current.id == item.id) current.copy(isBought = checked) else current
                        }
                        onItemBoughtChange(item, checked)
                    },
                    onAddToPantry = {
                        onAddBoughtItemToPantry(item)
                    },
                    onEdit = { editingItem = item }
                )
                }
            }
        }
    }

    editingItem?.let { item ->
        EditShoppingItemDialog(
            item = item,
            stores = stores,
            onDismiss = { editingItem = null },
            onConfirm = { name, quantity, storeId, note, category ->
                onItemEdit(item, name, quantity, storeId, note, category)
                editingItem = null
            },
            onScanBarcode = {
                editingItem = null
                onScanBarcode(item)
            },
            onDelete = {
                editingItem = null
                onItemDelete(item)
            }
        )
    }

    if (showFinishShoppingConfirmation) {
        AlertDialog(
            onDismissRequest = { showFinishShoppingConfirmation = false },
            title = { Text(stringResource(R.string.finish_shopping_title)) },
            text = {
                Text(pluralStringResource(R.plurals.move_checked, boughtItemCount, boughtItemCount))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showFinishShoppingConfirmation = false
                        onFinishShopping()
                    }
                ) { Text(stringResource(R.string.move_to_pantry)) }
            },
            dismissButton = {
                TextButton(onClick = { showFinishShoppingConfirmation = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
fun FilterBadge(storeSpecificCount: Int) {
    Surface(
        shape = RoundedCornerShape(50),
        color = TurquoiseLight,
        border = BorderStroke(1.dp, Turquoise.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Label,
                contentDescription = null,
                tint = TurquoiseDark,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (storeSpecificCount == 0) {
                    stringResource(R.string.available_any_store)
                } else {
                    pluralStringResource(R.plurals.store_specific_items, storeSpecificCount, storeSpecificCount)
                },
                color = TurquoiseDark,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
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
                text = stringResource(R.string.app_tagline),
                color = Turquoise,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.shopping_list),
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
fun ShoppingItemCard(
    item: ShoppingItem,
    storeName: String? = null,
    onImageClick: () -> Unit = {},
    onBoughtChange: (Boolean) -> Unit = {},
    onAddToPantry: () -> Unit = {},
    onEdit: () -> Unit = {}
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = item.isBought,
                onCheckedChange = onBoughtChange,
                colors = CheckboxDefaults.colors(
                    checkedColor = Turquoise,
                    uncheckedColor = Turquoise
                )
            )
            Spacer(modifier = Modifier.width(8.dp))
            // Scanned products show a small picture; recognising the pack beats reading a long name.
            item.imageUrl?.let { url ->
                AsyncImage(
                    model = url,
                    contentDescription = stringResource(R.string.product_image),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(6.dp)).clickable(onClick = onImageClick)
                )
                Spacer(modifier = Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.name,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Normal,
                        color = TextDark,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "[${item.quantity}]",
                        fontSize = 14.sp,
                        color = TextMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                if (!item.note.isNullOrBlank()) {
                    Text(item.note, fontSize = 13.sp, color = TextMedium, fontStyle = FontStyle.Italic, maxLines = 2)
                }
                if (item.isRestock) {
                    Text(stringResource(R.string.restock_label), fontSize = 11.sp, color = TurquoiseDark)
                }
                if (storeName != null) {
                    Spacer(modifier = Modifier.height(4.dp))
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
            IconButton(onClick = onEdit) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = stringResource(R.string.edit_item),
                    tint = Turquoise
                )
            }
            if (item.isBought) {
                IconButton(onClick = onAddToPantry) {
                    Icon(
                        imageVector = Icons.Default.Inventory2,
                        contentDescription = stringResource(R.string.add_bought_to_pantry),
                        tint = Turquoise
                    )
                }
            }
        }
    }
}

@Composable
fun BottomBar(
    onAddClick: () -> Unit = {},
    onPantryClick: () -> Unit = {}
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
            onClick = onPantryClick,
            modifier = Modifier.weight(1f).height(48.dp),
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, Turquoise),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Turquoise),
            contentPadding = PaddingValues(horizontal = 8.dp)
        ) {
            Icon(Icons.Default.Home, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(stringResource(R.string.pantry), fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
}

internal fun shoppingRows(items: List<ShoppingItem>, grouped: Boolean): List<GroupedRow<ShoppingItem>> =
    groupedRows(items, Categories.all, grouped, ShoppingItem::id, ShoppingItem::category)

// The open items as plain text, grouped by aisle, for sharing with someone without the app.
internal fun shareText(listName: String, items: List<ShoppingItem>, categoryLabel: (String?) -> String): String {
    val lines = mutableListOf(listName)
    groupedRows(items.filterNot { it.isBought }, Categories.all, true, ShoppingItem::id, ShoppingItem::category).forEach { row ->
        when (row) {
            is GroupedRow.Header -> lines += listOf("", categoryLabel(row.group))
            is GroupedRow.Item -> lines += buildString {
                append("• ").append(row.item.name)
                if (row.item.quantity > 1) append(" (").append(row.item.quantity).append(")")
                row.item.note?.takeIf { it.isNotBlank() }?.let { append(" – ").append(it) }
            }
        }
    }
    return lines.joinToString("\n")
}
