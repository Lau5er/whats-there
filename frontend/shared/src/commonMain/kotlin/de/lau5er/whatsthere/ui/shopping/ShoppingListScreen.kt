package de.lau5er.whatsthere.ui.shopping

import de.lau5er.whatsthere.ui.theme.OnTurquoise
import de.lau5er.whatsthere.ui.theme.Turquoise
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Share
import de.lau5er.whatsthere.ui.SetupHint
import de.lau5er.whatsthere.ui.SearchMatchText
import de.lau5er.whatsthere.ui.GroupHeader
import de.lau5er.whatsthere.resources.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.lau5er.whatsthere.data.Categories
import de.lau5er.whatsthere.data.StoreWithLocations
import de.lau5er.whatsthere.ui.AppAlertDialog
import de.lau5er.whatsthere.ui.AppMenu
import de.lau5er.whatsthere.ui.GroupedRow
import de.lau5er.whatsthere.ui.MainBottomBar
import de.lau5er.whatsthere.ui.MainTopBar
import de.lau5er.whatsthere.ui.PageHeader
import de.lau5er.whatsthere.ui.PageSelector
import de.lau5er.whatsthere.ui.PendingDelete
import de.lau5er.whatsthere.ui.UndoDeleteSnackbars
import de.lau5er.whatsthere.ui.readableWidth
import de.lau5er.whatsthere.ui.rememberShareText
import de.lau5er.whatsthere.ui.stores.StorePicker
import de.lau5er.whatsthere.ui.theme.BackgroundLight
import de.lau5er.whatsthere.ui.theme.TextDark
import de.lau5er.whatsthere.ui.theme.TextMedium
import de.lau5er.whatsthere.ui.theme.TurquoiseDark
import de.lau5er.whatsthere.ui.theme.TurquoiseLight
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Suppress("LongMethod") // half of it is the parameter list: everything the screen shows and reports
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShoppingListScreen(
    items: List<ShoppingItem>,
    menu: AppMenu,
    stores: List<StoreWithLocations> = emptyList(),
    onAddClick: () -> Unit = {},
    onPantryClick: (() -> Unit)? = {}, // null: the other page is shown next to this one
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
    listName: String? = null,
    lists: List<Pair<String, String>> = emptyList(),
    onSelectList: (String) -> Unit = {},
    // Next to the other page on a wide screen: a plain column header; sync and the general menu are in the
    // window bar, the list keeps its own entries (finish shopping, share).
    embedded: Boolean = false,
    isSmartOrdered: Boolean = false,
    showInviteHint: Boolean = false,
    onInviteFamily: () -> Unit = {},
    onDismissInviteHint: () -> Unit = {},
    onScanBarcode: (ShoppingItem) -> Unit = {}
) {
    var shoppingItems by remember(items) { mutableStateOf(items) }
    val share = rememberShareText()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var showFinishShoppingConfirmation by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<ShoppingItem?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    UndoDeleteSnackbars(pendingDeletes, snackbarHostState, onUndoDelete, onCommitDelete)
    LaunchedEffect(transferMessages) {
        transferMessages.collect { snackbarHostState.showSnackbar(it) }
    }
    val filteredItems = remember(shoppingItems, searchQuery, selectedStoreId) {
        filterShoppingItems(shoppingItems, searchQuery, selectedStoreId)
    }
    val boughtItemCount = shoppingItems.count { it.isBought }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            MainTopBar(
                embedded = embedded,
                searchPlaceholder = Res.string.search_items,
                isSearching = isSearching,
                onSearchingChange = { isSearching = it },
                searchQuery = searchQuery,
                onSearchQueryChange = { searchQuery = it },
                isSyncing = isSyncing,
                onRefresh = onRefresh,
                menu = menu,
                selector = { ListSelector(listName, lists, onSelectList, menu.onHouseholdsClick, it) },
                extraActions = { color ->
                    IconButton(
                        onClick = { scope.launch { share(listAsText(listName, shoppingItems)) } },
                        enabled = shoppingItems.any { !it.isBought }
                    ) {
                        Icon(Icons.Default.Share, contentDescription = stringResource(Res.string.share_list), tint = color)
                    }
                }
            )
        },
        // The main step at the end of a trip, so it shows itself once something is ticked off.
        floatingActionButton = {
            if (boughtItemCount > 0) ExtendedFloatingActionButton(
                onClick = { showFinishShoppingConfirmation = true },
                icon = { Icon(Icons.Default.Done, contentDescription = null) },
                text = { Text(stringResource(Res.string.finish_shopping_count, boughtItemCount)) },
                containerColor = Turquoise,
                contentColor = OnTurquoise
            )
        },
        bottomBar = {
            MainBottomBar(
                onAddClick = onAddClick,
                switchLabel = Res.string.pantry,
                switchIcon = Icons.Default.Home,
                onSwitchClick = onPantryClick
            )
        }
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding).background(BackgroundLight).readableWidth(),
            // Room below the last item for the "finish shopping" button, so it never hides an item.
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = if (boughtItemCount > 0) 88.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                StoreFilter(stores, selectedStoreId, onStoreFilterChange, storeSpecificCount = filteredItems.count { it.storeId != null })
            }
            if (showInviteHint) item { InviteHintCard(onInviteFamily, onDismissInviteHint) }
            if (listName == null) item { SetupHint(Res.string.no_list_hint, menu.onHouseholdsClick) }
            item { PageHeader(Res.string.shopping_list, itemCount = filteredItems.size, showTagline = !embedded) }
            if (isSmartOrdered) item { Text(stringResource(Res.string.smart_order_active), color = TurquoiseDark, fontSize = 12.sp) }
            if (isSearching && searchQuery.isNotEmpty()) item { SearchMatchText(filteredItems.size, shoppingItems.size, searchQuery) }
            shoppingItemRows(
                items = filteredItems,
                grouped = !isSmartOrdered,
                listState = listState,
                stores = stores,
                onBoughtChange = { item, checked ->
                    shoppingItems = shoppingItems.map { if (it.id == item.id) it.copy(isBought = checked) else it }
                    onItemBoughtChange(item, checked)
                },
                onDelete = onItemDelete,
                onShowProduct = onShowProduct,
                onAddToPantry = onAddBoughtItemToPantry,
                onEdit = { editingItem = it }
            )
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
        FinishShoppingDialog(
            boughtItemCount = boughtItemCount,
            onConfirm = {
                showFinishShoppingConfirmation = false
                onFinishShopping()
            },
            onDismiss = { showFinishShoppingConfirmation = false }
        )
    }
}

private suspend fun listAsText(listName: String?, items: List<ShoppingItem>): String {
    val headers = (Categories.all + null).associateWith { getString(Categories.header(it)) }
    return shareText(listName ?: getString(Res.string.shopping_list), items) { headers.getValue(it) }
}

@Composable
private fun ListSelector(
    listName: String?,
    lists: List<Pair<String, String>>,
    onSelectList: (String) -> Unit,
    onManage: () -> Unit,
    color: Color
) = PageSelector(
    Icons.Default.ShoppingCart, listName ?: stringResource(Res.string.shopping_list), stringResource(Res.string.switch_list),
    lists, onSelectList, stringResource(Res.string.manage_lists), onManage, color
)

// Grouped by store aisle unless the store's learned order applies.
private fun LazyListScope.shoppingItemRows(
    items: List<ShoppingItem>,
    grouped: Boolean,
    listState: LazyListState,
    stores: List<StoreWithLocations>,
    onBoughtChange: (ShoppingItem, Boolean) -> Unit,
    onDelete: (ShoppingItem) -> Unit,
    onShowProduct: (String) -> Unit,
    onAddToPantry: (ShoppingItem) -> Unit,
    onEdit: (ShoppingItem) -> Unit
) {
    val rows = shoppingRows(items, grouped)
    val displayed = rows.filterIsInstance<GroupedRow.Item<ShoppingItem>>().map { it.item }
    items(rows, key = { it.key }) { row ->
        when (row) {
            is GroupedRow.Header -> GroupHeader(Categories.header(row.group))
            is GroupedRow.Item -> SwipeToDelete(row.item.id, onDelete = { onDelete(row.item) }) {
                val item = row.item
                val scope = rememberCoroutineScope()
                ShoppingItemCard(
                    item = item,
                    storeName = stores.firstOrNull { it.chain.id == item.storeId }?.chain?.name,
                    onImageClick = { item.barcode?.let(onShowProduct) },
                    onBoughtChange = { checked ->
                        // Ticking off top to bottom keeps the next open items in view.
                        if (checked) autoScrollTarget(displayed, item.id)?.let { index ->
                            val headerItems = listState.layoutInfo.totalItemsCount - rows.size
                            val target = displayed[index].id
                            scope.launch { listState.animateScrollToItem(headerItems + rows.indexOfFirst { it.key == target }) }
                        }
                        onBoughtChange(item, checked)
                    },
                    onAddToPantry = { onAddToPantry(item) },
                    onEdit = { onEdit(item) }
                )
            }
        }
    }
}

@Composable
private fun StoreFilter(
    stores: List<StoreWithLocations>,
    selectedStoreId: String?,
    onStoreFilterChange: (String?) -> Unit,
    storeSpecificCount: Int
) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    StorePicker(
        stores = stores,
        selectedStoreId = selectedStoreId,
        onStoreSelected = onStoreFilterChange,
        emptySelectionLabel = stringResource(Res.string.all_stores)
    )
    if (selectedStoreId == null) {
        FilterBadge(storeSpecificCount = storeSpecificCount)
        return@Column
    }
    val selectedStore = stores.firstOrNull { it.chain.id == selectedStoreId }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(Res.string.showing_store_items, selectedStore?.chain?.name.orEmpty()),
            color = TurquoiseDark,
            fontSize = 12.sp,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = { onStoreFilterChange(null) }) { Text(stringResource(Res.string.clear)) }
    }
}

@Composable
private fun InviteHintCard(onInvite: () -> Unit, onDismiss: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = TurquoiseLight), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(Res.string.invite_hint_title), fontWeight = FontWeight.Bold, color = TextDark)
            Text(stringResource(Res.string.invite_hint_text), color = TextMedium, fontSize = 14.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onInvite) { Text(stringResource(Res.string.invite)) }
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.later)) }
            }
        }
    }
}

// Swipe left to delete; the item can be brought back with "Undo".
@Composable
private fun SwipeToDelete(itemId: String, onDelete: () -> Unit, content: @Composable () -> Unit) {
    // Plain remember, not saved: an item brought back by "Undo" starts unswiped.
    val swipe = remember(itemId) {
        SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, positionalThreshold = { it * SWIPE_DELETE_FRACTION })
    }
    SwipeToDismissBox(
        state = swipe,
        enableDismissFromStartToEnd = false,
        onDismiss = { if (it == SwipeToDismissBoxValue.EndToStart) onDelete() },
        backgroundContent = {
            Box(
                Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Icon(Icons.Default.Delete, stringResource(Res.string.delete), tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    ) { content() }
}

@Composable
private fun FinishShoppingDialog(boughtItemCount: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) = AppAlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(Res.string.finish_shopping_title)) },
    text = { Text(pluralStringResource(Res.plurals.move_checked, boughtItemCount, boughtItemCount)) },
    confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(Res.string.move_to_pantry)) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } }
)

private const val SWIPE_DELETE_FRACTION = 0.4f
