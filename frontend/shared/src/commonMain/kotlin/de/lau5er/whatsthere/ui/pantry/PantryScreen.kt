package de.lau5er.whatsthere.ui.pantry

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import de.lau5er.whatsthere.ui.TextInputDialog
import de.lau5er.whatsthere.ui.SetupHint
import de.lau5er.whatsthere.ui.SearchMatchText
import de.lau5er.whatsthere.ui.GroupHeader
import de.lau5er.whatsthere.resources.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.lau5er.whatsthere.data.Locations
import de.lau5er.whatsthere.data.StoreWithLocations
import de.lau5er.whatsthere.ui.AppMenu
import de.lau5er.whatsthere.ui.GroupedRow
import de.lau5er.whatsthere.ui.MainBottomBar
import de.lau5er.whatsthere.ui.MainTopBar
import de.lau5er.whatsthere.ui.PageHeader
import de.lau5er.whatsthere.ui.PageSelector
import de.lau5er.whatsthere.ui.PendingDelete
import de.lau5er.whatsthere.ui.UndoDeleteSnackbars
import de.lau5er.whatsthere.ui.groupedRows
import de.lau5er.whatsthere.ui.readableWidth
import de.lau5er.whatsthere.ui.theme.BackgroundLight
import de.lau5er.whatsthere.ui.theme.Turquoise
import de.lau5er.whatsthere.ui.theme.TurquoiseLight
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.jetbrains.compose.resources.stringResource

@Suppress("LongMethod") // half of it is the parameter list: everything the screen shows and reports
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantryScreen(
    items: List<PantryItem>,
    menu: AppMenu,
    stores: List<StoreWithLocations> = emptyList(),
    onAddClick: () -> Unit = {},
    onShoppingClick: (() -> Unit)? = {}, // null: the other page is shown next to this one
    onItemQuantityChange: (PantryItem, Int) -> Unit = { _, _ -> },
    onItemEdit: (PantryItem, String, Int, Int?, String?, String?, String?) -> Unit = { _, _, _, _, _, _, _ -> },
    onItemDelete: (PantryItem) -> Unit = {},
    onGroupRename: (PantryItem, String) -> Unit = { _, _ -> },
    photos: ItemPhotoActions = ItemPhotoActions(),
    onAddToShoppingList: (PantryItem, Int) -> Unit = { _, _ -> },
    isSyncing: Boolean = false,
    onRefresh: () -> Unit = {},
    operationMessages: Flow<String> = emptyFlow(),
    householdName: String? = null,
    households: List<Pair<String, String>> = emptyList(),
    onSelectHousehold: (String) -> Unit = {},
    // Next to the other page on a wide screen: a plain column header; sync and the menu are in the window bar.
    embedded: Boolean = false,
    onScanBarcode: (PantryItem) -> Unit = {},
    onConsumeClick: () -> Unit = {},
    onShowProduct: (String) -> Unit = {},
    pendingDeletes: Flow<PendingDelete> = emptyFlow(),
    onUndoDelete: (String) -> Unit = {},
    onCommitDelete: (String) -> Unit = {},
    groupedByLocation: Boolean = true,
    onGroupedByLocationChange: (Boolean) -> Unit = {},
    sort: PantrySort = PantrySort.Name,
    onSortChange: (PantrySort) -> Unit = {}
) {
    var pantryItems by remember(items) { mutableStateOf(items) }
    var searchQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<PantryItem?>(null) }
    var addingToShoppingList by remember { mutableStateOf<PantryItem?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    UndoDeleteSnackbars(pendingDeletes, snackbarHostState, onUndoDelete, onCommitDelete)
    LaunchedEffect(operationMessages) {
        operationMessages.collect { snackbarHostState.showSnackbar(it) }
    }
    val entries = remember(pantryItems) { groupAlternatives(pantryItems) }
    val filteredItems = remember(entries, searchQuery) {
        entries.filter { entry ->
            searchQuery.isBlank() || (entry.alternatives + entry).any { it.name.contains(searchQuery, ignoreCase = true) }
        }
    }
    var renamingGroup by remember { mutableStateOf<PantryItem?>(null) }
    var openGroups by remember { mutableStateOf(emptySet<String>()) }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            PantryTopBar(
                embedded = embedded,
                isSearching = isSearching,
                onSearchingChange = { isSearching = it },
                searchQuery = searchQuery,
                onSearchQueryChange = { searchQuery = it },
                isSyncing = isSyncing,
                onRefresh = onRefresh,
                menu = menu,
                householdName = householdName,
                households = households,
                onSelectHousehold = onSelectHousehold,
                onConsumeClick = onConsumeClick
            )
        },
        bottomBar = {
            MainBottomBar(
                onAddClick = onAddClick,
                switchLabel = Res.string.shopping,
                switchIcon = Icons.Default.ShoppingCart,
                onSwitchClick = onShoppingClick
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).background(BackgroundLight).readableWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (householdName == null) item { SetupHint(Res.string.no_household_hint, menu.onHouseholdsClick) }
            item { PageHeader(Res.string.pantry_items, itemCount = filteredItems.size) }
            item { PantryOrderChips(groupedByLocation, onGroupedByLocationChange, sort, onSortChange) }
            if (isSearching && searchQuery.isNotEmpty()) item { SearchMatchText(filteredItems.size, entries.size, searchQuery) }
            pantryRows(
                items = sortPantry(filteredItems, sort),
                grouped = groupedByLocation,
                stores = stores,
                openGroups = openGroups,
                onGroupOpen = { id, open -> openGroups = if (open) openGroups + id else openGroups - id },
                onGroupRename = { renamingGroup = it },
                onQuantityChange = { item, newQuantity ->
                    pantryItems = pantryItems.map { if (it.id == item.id) it.copy(quantity = newQuantity) else it }
                    onItemQuantityChange(item, newQuantity)
                },
                onDelete = onItemDelete,
                onShowProduct = onShowProduct,
                onAddToShoppingList = { addingToShoppingList = it },
                onEdit = { editingItem = it }
            )
        }
    }

    editingItem?.let { item ->
        EditPantryItemDialog(
            item = item,
            stores = stores,
            onDismiss = { editingItem = null },
            onConfirm = { name, quantity, target, storeId, location, group ->
                onItemEdit(item, name, quantity, target, storeId, location, group)
                editingItem = null
            },
            onScanBarcode = {
                editingItem = null
                onScanBarcode(item)
            },
            photos = photos,
            suggestGroups = { suggestGroups(items, it, item.id) }
        )
    }
    renamingGroup?.let { group ->
        TextInputDialog(
            stringResource(Res.string.rename_group), stringResource(Res.string.name), group.name, onDismiss = { renamingGroup = null }
        ) { name ->
            onGroupRename(group, name)
            renamingGroup = null
        }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PantryTopBar(
    embedded: Boolean,
    isSearching: Boolean,
    onSearchingChange: (Boolean) -> Unit,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    isSyncing: Boolean,
    onRefresh: () -> Unit,
    menu: AppMenu,
    householdName: String?,
    households: List<Pair<String, String>>,
    onSelectHousehold: (String) -> Unit,
    onConsumeClick: () -> Unit
) = MainTopBar(
    embedded = embedded,
    searchPlaceholder = Res.string.search_pantry,
    isSearching = isSearching,
    onSearchingChange = onSearchingChange,
    searchQuery = searchQuery,
    onSearchQueryChange = onSearchQueryChange,
    isSyncing = isSyncing,
    onRefresh = onRefresh,
    menu = menu,
    selector = { color ->
        PageSelector(
            Icons.Default.Home, householdName ?: stringResource(Res.string.pantry), stringResource(Res.string.switch_household),
            households, onSelectHousehold, stringResource(Res.string.households_and_lists), menu.onHouseholdsClick, color
        )
    },
    extraActions = { color ->
        IconButton(onClick = onConsumeClick) {
            Icon(Icons.Default.QrCodeScanner, contentDescription = stringResource(Res.string.consume_by_scan), tint = color)
        }
    }
)

// Grouped by where things are kept (fridge, freezer, cupboard) once any item has a place.
private fun LazyListScope.pantryRows(
    items: List<PantryItem>,
    grouped: Boolean,
    stores: List<StoreWithLocations>,
    openGroups: Set<String>,
    onGroupOpen: (String, Boolean) -> Unit,
    onGroupRename: (PantryItem) -> Unit,
    onQuantityChange: (PantryItem, Int) -> Unit,
    onDelete: (PantryItem) -> Unit,
    onShowProduct: (String) -> Unit,
    onAddToShoppingList: (PantryItem) -> Unit,
    onEdit: (PantryItem) -> Unit
) = items(groupedRows(items, Locations.all, grouped, PantryItem::id, PantryItem::location), key = { it.key }) { row ->
    when (row) {
        is GroupedRow.Header -> GroupHeader(Locations.label(row.group))
        is GroupedRow.Item -> {
            val entry = row.item
            val open = entry.id in openGroups
            // What belongs together is in one frame.
            val frame = RoundedCornerShape(14.dp)
            val grouped = Modifier.background(TurquoiseLight, frame).border(1.dp, Turquoise, frame).padding(8.dp)
            Column(if (entry.alternatives.isEmpty()) Modifier else grouped, Arrangement.spacedBy(8.dp)) {
                if (entry.alternatives.isNotEmpty())
                    PantryGroupCard(
                        entry, open, { onGroupOpen(entry.id, it) }, onQuantityChange, { onGroupRename(entry) }
                    ) { onAddToShoppingList(entry) }
                val cards = entry.alternatives.ifEmpty { listOf(entry) }.takeIf { entry.alternatives.isEmpty() || open }.orEmpty()
                cards.forEach { item ->
                    PantryItemCard(
                        item = if (item === entry) item else item.copy(targetQuantity = null), // the target is the group's
                        storeName = stores.firstOrNull { it.chain.id == item.storeId }?.chain?.name,
                        onQuantityChange = { onQuantityChange(item, it) },
                        onDelete = { onDelete(item) },
                        onImageClick = { item.barcode?.let(onShowProduct) },
                        onAddToShoppingList = { onAddToShoppingList(item) },
                        onEdit = { onEdit(item) }
                    )
                }
            }
        }
    }
}

// Group by storage place on or off; alphabetical or what is running low first.
@Composable
private fun PantryOrderChips(
    groupedByLocation: Boolean,
    onGroupedByLocationChange: (Boolean) -> Unit,
    sort: PantrySort,
    onSortChange: (PantrySort) -> Unit
) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    FilterChip(
        selected = groupedByLocation,
        onClick = { onGroupedByLocationChange(!groupedByLocation) },
        label = { Text(stringResource(Res.string.sort_by_location)) }
    )
    FilterChip(
        selected = sort == PantrySort.Name,
        onClick = { onSortChange(PantrySort.Name) },
        label = { Text(stringResource(Res.string.sort_by_name)) }
    )
    FilterChip(
        selected = sort == PantrySort.Quantity,
        onClick = { onSortChange(PantrySort.Quantity) },
        label = { Text(stringResource(Res.string.sort_by_quantity)) }
    )
}
