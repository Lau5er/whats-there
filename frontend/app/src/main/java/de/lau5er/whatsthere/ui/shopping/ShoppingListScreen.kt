package de.lau5er.whatsthere.ui.shopping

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
    val store: String? = null,
    val price: String? = null,
    val isBought: Boolean = false,
    val id: String = java.util.UUID.randomUUID().toString(),
    val barcode: String? = null,
    val storeId: String? = null,
    val isGeneric: Boolean = true
)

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
                color = Color.White.copy(alpha = 0.7f),
                shape = RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 12.dp),
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(
            color = Color.White,
            fontSize = 15.sp
        ),
        cursorBrush = SolidColor(Color.White),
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
                            text = "Search items...",
                            color = Color.White.copy(alpha = 0.7f),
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
                            contentDescription = "Clear search",
                            tint = Color.White,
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
    onItemEdit: (ShoppingItem, String, Int, String?) -> Unit = { _, _, _, _ -> },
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
    isSmartOrdered: Boolean = false
) {
    var shoppingItems by remember(items) { mutableStateOf(items) }
    var listMenuExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showFinishShoppingConfirmation by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<ShoppingItem?>(null) }
    val searchFocusRequester = remember { FocusRequester() }
    val snackbarHostState = remember { SnackbarHostState() }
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
                                        tint = Color.White,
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
                                                color = Color.White,
                                                fontSize = 18.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1
                                            )
                                            Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(R.string.switch_list), tint = Color.White)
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
                                            contentDescription = "Search",
                                            tint = Color.White,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                    IconButton(onClick = onRefresh, enabled = !isSyncing) {
                                        if (isSyncing) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(20.dp),
                                                color = Color.White,
                                                strokeWidth = 2.dp
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.Refresh,
                                                contentDescription = "Refresh",
                                                tint = Color.White,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                    }
                                    Box {
                                        IconButton(onClick = { menuExpanded = true }) {
                                            Icon(
                                                imageVector = Icons.Default.MoreVert,
                                                contentDescription = "More",
                                                tint = Color.White,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = menuExpanded,
                                            onDismissRequest = { menuExpanded = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Full sync") },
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
                                                text = { Text("Manage stores") },
                                                onClick = {
                                                    menuExpanded = false
                                                    onStoresClick()
                                                }
                                            )
                                            HorizontalDivider()
                                            DropdownMenuItem(
                                                text = { Text("Finish shopping ($boughtItemCount)") },
                                                enabled = boughtItemCount > 0,
                                                onClick = {
                                                    menuExpanded = false
                                                    showFinishShoppingConfirmation = true
                                                }
                                            )
                                            HorizontalDivider()
                                            DropdownMenuItem(
                                                text = { Text("Log out") },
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
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Turquoise,
                    titleContentColor = Color.White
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
                        emptySelectionLabel = "All stores"
                    )
                    if (selectedStoreId != null) {
                        val selectedStore = stores.firstOrNull { it.chain.id == selectedStoreId }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Showing ${selectedStore?.chain?.name ?: "selected store"} + general items",
                                color = TurquoiseDark,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { onStoreFilterChange(null) }) {
                                Text("Clear")
                            }
                        }
                    } else {
                        FilterBadge(storeSpecificCount = filteredItems.count { it.storeId != null })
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
                        text = "${filteredItems.size} of ${shoppingItems.size} items match \"$searchQuery\"",
                        color = TextMedium,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
            }

            items(filteredItems, key = { it.id }) { item ->
                ShoppingItemCard(
                    item = item,
                    storeName = stores.firstOrNull { it.chain.id == item.storeId }?.chain?.name,
                    onBoughtChange = { checked ->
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

    editingItem?.let { item ->
        EditShoppingItemDialog(
            item = item,
            stores = stores,
            onDismiss = { editingItem = null },
            onConfirm = { name, quantity, storeId ->
                onItemEdit(item, name, quantity, storeId)
                editingItem = null
            }
        )
    }

    if (showFinishShoppingConfirmation) {
        AlertDialog(
            onDismissRequest = { showFinishShoppingConfirmation = false },
            title = { Text("Finish shopping?") },
            text = {
                Text("Move all $boughtItemCount checked ${if (boughtItemCount == 1) "item" else "items"} to your pantry?")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showFinishShoppingConfirmation = false
                        onFinishShopping()
                    }
                ) { Text("Move to pantry") }
            },
            dismissButton = {
                TextButton(onClick = { showFinishShoppingConfirmation = false }) {
                    Text("Cancel")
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
                    "Available at any store"
                } else {
                    "$storeSpecificCount store-specific items"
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
                text = "WHAT'S THERE?",
                color = Turquoise,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Shopping list",
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = TextDark
            )
        }
        Text(
            text = "$itemCount items",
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
                if (item.store != null && item.price != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = LidlBadge
                    ) {
                        Text(
                            text = "${item.store} ${item.price}",
                            color = LidlRed,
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
                    contentDescription = "Edit item",
                    tint = Turquoise
                )
            }
            if (item.isBought) {
                IconButton(onClick = onAddToPantry) {
                    Icon(
                        imageVector = Icons.Default.Inventory2,
                        contentDescription = "Add bought item to pantry",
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
                contentColor = Color.White
            ),
            contentPadding = PaddingValues(horizontal = 8.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Add", fontSize = 16.sp, fontWeight = FontWeight.Medium)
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
            Text("Pantry", fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
}