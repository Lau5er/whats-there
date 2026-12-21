package de.lau5er.whatsthere

import kotlinx.coroutines.flow.StateFlow
import de.lau5er.whatsthere.ui.households.HouseholdsScreen
import de.lau5er.whatsthere.ui.admin.AdminScreen
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import de.lau5er.whatsthere.data.ProductRepository
import de.lau5er.whatsthere.data.StoreWithLocations
import de.lau5er.whatsthere.network.AuthRepository
import de.lau5er.whatsthere.ui.onboarding.LoginScreen
import de.lau5er.whatsthere.ui.onboarding.ServerConnectionScreen
import de.lau5er.whatsthere.ui.pantry.PantryScreen
import de.lau5er.whatsthere.ui.pantry.PantryViewModel
import de.lau5er.whatsthere.ui.scan.ScanScreen
import de.lau5er.whatsthere.ui.shopping.ShoppingListScreen
import de.lau5er.whatsthere.ui.shopping.ShoppingListViewModel
import de.lau5er.whatsthere.ui.stores.StoreViewModel
import de.lau5er.whatsthere.ui.stores.StoresScreen
import de.lau5er.whatsthere.sync.SyncScheduler

@Composable
fun AppNavigation(
    navController: NavHostController,
    isSessionLoaded: Boolean,
    isServerConfigured: Boolean,
    isLoggedIn: Boolean,
    authRepository: AuthRepository,
    productRepository: ProductRepository,
    stores: List<StoreWithLocations>,
    shoppingListViewModel: ShoppingListViewModel,
    pantryViewModel: PantryViewModel,
    storeViewModel: StoreViewModel,
    selectedStoreId: String?,
    onSelectedStoreChange: (String?) -> Unit,
    onLogoutClick: () -> Unit,
    onServerConnected: () -> Unit,
    onLoginCompleted: () -> Unit,
    currentLocationId: StateFlow<String?>,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    NavHost(
        navController = navController,
        startDestination = "session",
        modifier = modifier
    ) {
        composable("session") {
            if (!isSessionLoaded) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else {
                val destination = when {
                    !isServerConfigured -> "server"
                    !isLoggedIn -> "login"
                    else -> "shopping"
                }
                androidx.compose.runtime.LaunchedEffect(destination) {
                    navController.navigate(destination) {
                        popUpTo("session") { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
        }
        composable("server") {
            ServerConnectionScreen(
                authRepository = authRepository,
                onConnected = {
                    onServerConnected()
                    navController.navigate("login") {
                        popUpTo("server") { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }
        composable("login") {
            LoginScreen(
                authRepository = authRepository,
                onLoggedIn = {
                    onLoginCompleted()
                    SyncScheduler.enqueueOneTime(context)
                    SyncScheduler.schedulePeriodic(context)
                    navController.navigate("shopping") {
                        popUpTo(navController.graph.id) { inclusive = true }
                    }
                },
                onChangeServer = { navController.navigate("server") }
            )
        }
        composable("shopping") {
            val items by shoppingListViewModel.items.collectAsStateWithLifecycle()
            val syncing by shoppingListViewModel.isSyncing.collectAsStateWithLifecycle()
            val currentList by shoppingListViewModel.currentList.collectAsStateWithLifecycle()
            val lists by shoppingListViewModel.lists.collectAsStateWithLifecycle()
            val locationId by currentLocationId.collectAsStateWithLifecycle()
            ShoppingListScreen(
                listName = currentList?.name,
                lists = lists.map { it.id to it.name },
                onSelectList = shoppingListViewModel::selectList,
                onHouseholdsClick = { navController.navigate("households") },
                isSmartOrdered = locationId != null,
                items = items,
                stores = stores,
                transferMessages = shoppingListViewModel.messages,
                isSyncing = syncing,
                onRefresh = { shoppingListViewModel.refresh() },
                onFullSync = { shoppingListViewModel.refresh(fullSync = true) },
                onAddClick = { navController.navigate("scan/shopping") },
                onPantryClick = { navController.navigate("pantry") },
                onLogoutClick = onLogoutClick,
                onStoresClick = { navController.navigate("stores") },
                onItemBoughtChange = { item, checked ->
                    shoppingListViewModel.toggleBought(item, checked)
                },
                onAddBoughtItemToPantry = { item ->
                    shoppingListViewModel.addBoughtItemToPantry(item.id, item.name)
                },
                onFinishShopping = shoppingListViewModel::finishShopping,
                onItemEdit = { item, name, quantity, storeId ->
                    shoppingListViewModel.updateItem(item.id, name, quantity, storeId)
                },
                selectedStoreId = selectedStoreId,
                onStoreFilterChange = onSelectedStoreChange
            )
        }
        composable("pantry") {
            val items by pantryViewModel.items.collectAsStateWithLifecycle()
            val syncing by pantryViewModel.isSyncing.collectAsStateWithLifecycle()
            val household by pantryViewModel.currentHousehold.collectAsStateWithLifecycle()
            val households by pantryViewModel.households.collectAsStateWithLifecycle()
            PantryScreen(
                householdName = household?.name,
                households = households.map { it.id to it.name },
                onSelectHousehold = pantryViewModel::selectHousehold,
                onHouseholdsClick = { navController.navigate("households") },
                items = items,
                stores = stores,
                isSyncing = syncing,
                onRefresh = { pantryViewModel.refresh() },
                onFullSync = { pantryViewModel.refresh(fullSync = true) },
                onAddClick = { navController.navigate("scan/pantry") },
                onShoppingClick = { navController.navigate("shopping") },
                onLogoutClick = onLogoutClick,
                operationMessages = pantryViewModel.messages,
                onStoresClick = { navController.navigate("stores") },
                onItemQuantityChange = { item, newQuantity ->
                    pantryViewModel.updateQuantity(item.id, newQuantity)
                },
                onItemEdit = { item, name, quantity, expiryDate, storeId ->
                    pantryViewModel.updateItem(item.id, name, quantity, expiryDate, storeId)
                },
                onItemDelete = { item -> pantryViewModel.deleteItem(item.id) },
                onAddToShoppingList = pantryViewModel::addToShoppingList
            )
        }
        composable("households") {
            HouseholdsScreen(
                viewModel = viewModel(),
                onBack = { navController.popBackStack() },
                onAdminClick = { navController.navigate("admin") }
            )
        }
        composable("admin") {
            AdminScreen(viewModel = viewModel(), onBack = { navController.popBackStack() })
        }
        composable("stores") {
            StoresScreen(
                stores = stores,
                onBack = { navController.popBackStack() },
                onAddStore = storeViewModel::addStore,
                onUpdateStore = storeViewModel::updateStore,
                onDeleteStore = storeViewModel::deleteStore,
                onAddLocation = storeViewModel::addLocation,
                onUpdateLocation = storeViewModel::updateLocation,
                onDeleteLocation = storeViewModel::deleteLocation,
                onSearchAddress = storeViewModel::autocompleteAddress,
                operationMessages = storeViewModel.messages
            )
        }
        composable("scan/shopping") {
            ScanScreen(
                productRepository = productRepository,
                stores = stores,
                target = "shopping",
                onItemConfirmed = { name, quantity, barcode, _, _, _, storeId ->
                    shoppingListViewModel.addItem(name, quantity, barcode, storeId)
                    navController.popBackStack()
                },
                onBack = { navController.popBackStack() }
            )
        }
        composable("scan/pantry") {
            ScanScreen(
                productRepository = productRepository,
                stores = stores,
                target = "pantry",
                onItemConfirmed = { name, quantity, barcode, expiryDate, _, imageUrl, storeId ->
                    pantryViewModel.addItem(name, quantity, barcode, expiryDate, imageUrl, storeId)
                    navController.popBackStack()
                },
                onBack = { navController.popBackStack() }
            )
        }
    }
}
