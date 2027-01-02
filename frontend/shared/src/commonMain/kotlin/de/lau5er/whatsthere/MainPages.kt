package de.lau5er.whatsthere

import de.lau5er.whatsthere.ui.pantry.ItemPhotoActions
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import de.lau5er.whatsthere.data.StoreWithLocations
import de.lau5er.whatsthere.resources.refresh
import de.lau5er.whatsthere.ui.AppMenu
import de.lau5er.whatsthere.ui.InviteDialog
import de.lau5er.whatsthere.ui.WindowBar
import de.lau5er.whatsthere.ui.inviteLink
import de.lau5er.whatsthere.ui.pantry.PantryScreen
import de.lau5er.whatsthere.ui.pantry.PantryViewModel
import de.lau5er.whatsthere.ui.shopping.ChooseAlternativeDialog
import de.lau5er.whatsthere.ui.shopping.ShoppingListScreen
import de.lau5er.whatsthere.ui.shopping.ShoppingListViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map

// The two main pages, alone (phone) or side by side (wide window).

@Composable
internal fun ShoppingPage(
    viewModel: ShoppingListViewModel,
    navController: NavHostController,
    menu: AppMenu,
    stores: List<StoreWithLocations>,
    selectedStoreId: String?,
    onSelectedStoreChange: (String?) -> Unit,
    currentLocationId: StateFlow<String?>,
    onShowProduct: (String) -> Unit,
    alone: Boolean
) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val syncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    val currentList by viewModel.currentList.collectAsStateWithLifecycle()
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    val locationId by currentLocationId.collectAsStateWithLifecycle()
    val showInviteHint by viewModel.showInviteHint.collectAsStateWithLifecycle()
    val invite by viewModel.invite.collectAsStateWithLifecycle()
    invite?.let {
        InviteDialog(it.code, inviteLink(viewModel.serverUrl, it.code), it.expiresAt) { viewModel.invite.value = null }
    }
    val choice by viewModel.choice.collectAsStateWithLifecycle()
    choice?.let { (item, alternatives) ->
        ChooseAlternativeDialog(alternatives, { viewModel.addBoughtItemToPantry(item.id, item.name, it) }) { viewModel.choice.value = null }
    }
    ShoppingListScreen(
        items = items,
        menu = menu,
        showInviteHint = showInviteHint,
        onInviteFamily = viewModel::inviteFamily,
        onDismissInviteHint = viewModel::dismissInviteHint,
        listName = currentList?.name,
        lists = lists.map { it.id to it.name },
        onSelectList = viewModel::selectList,
        embedded = !alone,
        isSmartOrdered = locationId != null,
        stores = stores,
        transferMessages = viewModel.messages,
        isSyncing = syncing,
        onRefresh = viewModel::refresh,
        onAddClick = { navController.navigate("scan/shopping") },
        onPantryClick = if (alone) ({ navController.openPantry() }) else null,
        onItemBoughtChange = viewModel::toggleBought,
        onAddBoughtItemToPantry = viewModel::putAway,
        onFinishShopping = viewModel::finishShopping,
        onScanBarcode = { navController.navigate("scan/link/shopping/${it.id}") },
        onShowProduct = onShowProduct,
        onItemDelete = viewModel::deleteItem,
        pendingDeletes = viewModel.pendingDeletes,
        onUndoDelete = viewModel::undoDelete,
        onCommitDelete = viewModel::commitDelete,
        onItemEdit = { item, name, quantity, storeId, note, category ->
            viewModel.updateItem(item.id, name, quantity, storeId, note, category)
        },
        selectedStoreId = selectedStoreId,
        onStoreFilterChange = onSelectedStoreChange
    )
}

@Composable
internal fun PantryPage(
    viewModel: PantryViewModel,
    navController: NavHostController,
    menu: AppMenu,
    stores: List<StoreWithLocations>,
    onShowProduct: (String) -> Unit,
    alone: Boolean
) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val syncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    val household by viewModel.currentHousehold.collectAsStateWithLifecycle()
    val households by viewModel.households.collectAsStateWithLifecycle()
    PantryScreen(
        items = items,
        menu = menu,
        householdName = household?.name,
        households = households.map { it.id to it.name },
        onSelectHousehold = viewModel::selectHousehold,
        embedded = !alone,
        stores = stores,
        isSyncing = syncing,
        onRefresh = viewModel::refresh,
        onAddClick = { navController.navigate("scan/pantry") },
        onShoppingClick = if (alone) ({ navController.openShopping() }) else null,
        operationMessages = viewModel.messages,
        onItemQuantityChange = { item, newQuantity -> viewModel.updateQuantity(item.id, newQuantity) },
        onScanBarcode = { navController.navigate("scan/link/pantry/${it.id}") },
        onConsumeClick = { navController.navigate("scan/consume") },
        onItemEdit = { item, name, quantity, target, storeId, location, group ->
            viewModel.updateItem(item.id, name, quantity, storeId, target, location, group)
        },
        onItemDelete = viewModel::deleteItem,
        onGroupRename = viewModel::renameGroup,
        photos = ItemPhotoActions(viewModel::addPhoto, viewModel::removePhoto),
        onShowProduct = onShowProduct,
        pendingDeletes = viewModel.pendingDeletes,
        onUndoDelete = viewModel::undoDelete,
        onCommitDelete = viewModel::commitDelete,
        onAddToShoppingList = viewModel::addToShoppingList,
        groupedByLocation = viewModel.groupedByLocation.collectAsStateWithLifecycle().value,
        onGroupedByLocationChange = viewModel::setGroupedByLocation,
        sort = viewModel.sort.collectAsStateWithLifecycle().value,
        onSortChange = viewModel::setSort
    )
}

// Wide windows (desktop browser, tablets) show pantry and shopping list side by side under one window bar;
// narrower ones only [single], as in the phone app.
@Composable
internal fun MainPages(
    isSyncing: Boolean,
    onRefresh: () -> Unit,
    menu: AppMenu,
    single: @Composable () -> Unit,
    pantry: @Composable () -> Unit,
    shopping: @Composable () -> Unit
) = BoxWithConstraints {
    if (maxWidth < SIDE_BY_SIDE_MIN_WIDTH) {
        single()
        return@BoxWithConstraints
    }
    Column(Modifier.fillMaxSize()) {
        WindowBar(isSyncing = isSyncing, onRefresh = onRefresh, menu = menu)
        Row(Modifier.weight(1f)) {
            Box(Modifier.weight(1f)) { pantry() }
            VerticalDivider()
            Box(Modifier.weight(1f)) { shopping() }
        }
    }
}

private val SIDE_BY_SIDE_MIN_WIDTH = 1000.dp
