package de.lau5er.whatsthere.ui.shopping

import de.lau5er.whatsthere.ui.userMessage
import de.lau5er.whatsthere.data.resultOf
import de.lau5er.whatsthere.resources.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.data.SmartOrder
import de.lau5er.whatsthere.data.local.HouseholdEntity
import de.lau5er.whatsthere.data.local.PantryItemEntity
import de.lau5er.whatsthere.data.local.ShoppingListEntity
import de.lau5er.whatsthere.network.model.InviteResponse
import de.lau5er.whatsthere.sync.SyncScheduler
import de.lau5er.whatsthere.ui.PendingDelete
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalCoroutinesApi::class)
class ShoppingListViewModel : ViewModel() {
    private val app = AppContainer.instance
    private val hidden = MutableStateFlow(emptySet<String>())

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    val lists: StateFlow<List<ShoppingListEntity>> = app.lists.observeLists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val currentList: StateFlow<ShoppingListEntity?> = app.currentList
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val households: StateFlow<List<HouseholdEntity>> = app.db.householdDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // In a known store location the list follows that store's learned walking order.
    val items: StateFlow<List<ShoppingItem>> = app.currentList
        .flatMapLatest { list -> list?.let { app.shopping.observeItems(it.id) } ?: flowOf(emptyList()) }
        .combine(app.currentLocationId.flatMapLatest { location ->
            location?.let { app.db.checkoffEventDao().observeForLocation(it) } ?: flowOf(emptyList())
        }) { items, events -> SmartOrder.sort(items, events) }
        .combine(hidden) { items, hiddenIds -> items.filterNot { it.id in hiddenIds } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // "Invite your family" while you are alone in your household, until dismissed.
    val showInviteHint: StateFlow<Boolean> = combine(
        app.currentHousehold, app.db.householdDao().observeMembers(), app.session.observeInviteHintDismissed()
    ) { household, members, dismissed ->
        household != null && !dismissed && members.count { it.householdId == household.id } == 1
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val invite = MutableStateFlow<InviteResponse?>(null)
    val serverUrl: String get() = app.session.serverUrl

    fun dismissInviteHint() {
        app.session.inviteHintDismissed = true
    }

    fun inviteFamily() = run(Res.string.err_invite) {
        val household = app.currentHousehold.first() ?: return@run
        invite.value = app.households.invite(household.id).getOrThrow()
    }

    suspend fun suggestNames(prefix: String): List<String> =
        if (prefix.isBlank()) emptyList() else app.db.shoppingListItemDao().suggestNames(prefix.trim())

    val isSyncing: StateFlow<Boolean> = SyncScheduler.isManualSyncRunning
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private suspend fun str(id: StringResource, vararg args: Any): String = getString(id, *args)

    fun refresh(fullSync: Boolean = false) {
        SyncScheduler.enqueueManual(fullSync)
    }

    fun selectList(id: String) {
        app.session.currentListId = id
    }

    fun createList(name: String, householdId: String?) = run(Res.string.err_create_list) {
        app.session.currentListId = app.lists.create(name, householdId)
    }

    fun addItem(
        name: String, quantity: Int, barcode: String?, storeId: String? = null, note: String? = null, category: String? = null
    ) = run(Res.string.err_add_item) {
        val list = currentList.value ?: app.currentList.first() ?: error(str(Res.string.need_list))
        app.shopping.add(list.id, name, quantity, barcode, storeId, note, category)
    }

    fun toggleBought(item: ShoppingItem, checked: Boolean) = run(Res.string.err_update_item) {
        app.shopping.setBought(item.id, checked)
        val location = app.currentLocationId.value
        if (checked && location != null) app.recordCheckoff(location, item.name, item.barcode)
    }

    fun updateItem(
        id: String,
        name: String,
        quantity: Int,
        storeId: String?,
        note: String?,
        category: String?
    ) = run(Res.string.err_update_item) {
        app.shopping.update(id, name, quantity, storeId, note, category)
    }

    fun linkBarcode(id: String, barcode: String, product: de.lau5er.whatsthere.data.ProductInfo?) = run(Res.string.err_update_item) {
        app.shopping.linkBarcode(id, barcode, product?.name, product?.category)
        _messages.send(product?.name?.let { str(Res.string.linked_to, it) } ?: str(Res.string.barcode_saved))
    }

    // Deleting hides the item and offers "Undo"; the delete is only sent once that chance is gone.
    private val _pendingDeletes = Channel<PendingDelete>(Channel.BUFFERED)
    val pendingDeletes = _pendingDeletes.receiveAsFlow()

    fun deleteItem(item: ShoppingItem) {
        hidden.value += item.id
        _pendingDeletes.trySend(PendingDelete(item.id, item.name))
    }

    fun undoDelete(id: String) {
        hidden.value -= id
    }

    fun commitDelete(id: String) = run(Res.string.err_delete_item) {
        app.shopping.delete(id)
        hidden.value -= id
    }

    // Set while the user has to say which of several alternatives a bought item is.
    val choice = MutableStateFlow<Pair<ShoppingItem, List<PantryItemEntity>>?>(null)

    fun putAway(item: ShoppingItem) {
        viewModelScope.launch {
            val alternatives = app.currentHousehold.first()?.let { app.shopping.alternativesFor(item.id, it.id) }.orEmpty()
            if (alternatives.size > 1) choice.value = item to alternatives
            else addBoughtItemToPantry(item.id, item.name)
        }
    }

    fun addBoughtItemToPantry(id: String, name: String, pantryItemId: String? = null) = run(Res.string.err_move_to_pantry) {
        choice.value = null
        app.shopping.moveToPantry(id, requireHousehold(), pantryItemId)
        _messages.send(str(Res.string.added_to_pantry, name))
    }

    fun finishShopping() = run(Res.string.err_finish_shopping) {
        val list = currentList.value ?: return@run
        val count = app.shopping.moveBoughtToPantry(list.id, requireHousehold())
        _messages.send(if (count > 0) getPluralString(Res.plurals.moved_to_pantry, count, count) else str(Res.string.nothing_to_move))
    }

    private suspend fun requireHousehold(): String =
        app.currentHousehold.first()?.id ?: error(str(Res.string.need_household))

    private fun run(failure: StringResource, operation: suspend () -> Unit) {
        viewModelScope.launch {
            resultOf {
                operation()
                SyncScheduler.enqueueOneTime()
            }.onFailure { e ->
                _messages.send(str(Res.string.error_with_reason, str(failure), e.userMessage()))
            }
        }
    }
}
