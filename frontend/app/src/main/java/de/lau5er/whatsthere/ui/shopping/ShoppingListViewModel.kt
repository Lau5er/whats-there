package de.lau5er.whatsthere.ui.shopping

import de.lau5er.whatsthere.ui.PendingDelete
import de.lau5er.whatsthere.network.model.InviteResponse
import kotlinx.coroutines.flow.MutableStateFlow
import de.lau5er.whatsthere.R
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.data.SmartOrder
import de.lau5er.whatsthere.data.local.HouseholdEntity
import de.lau5er.whatsthere.data.local.ShoppingListEntity
import de.lau5er.whatsthere.sync.SyncScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class ShoppingListViewModel(application: Application) : AndroidViewModel(application) {
    private val app = AppContainer.get(application)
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

    fun inviteFamily() = run(R.string.err_invite) {
        val household = app.currentHousehold.first() ?: return@run
        invite.value = app.households.invite(household.id).getOrThrow()
    }

    suspend fun suggestNames(prefix: String): List<String> =
        if (prefix.isBlank()) emptyList() else app.db.shoppingListItemDao().suggestNames(prefix.trim())

    val isSyncing: StateFlow<Boolean> = WorkManager.getInstance(application)
        .getWorkInfosForUniqueWorkFlow(SyncScheduler.MANUAL_WORK_NAME)
        .map { infos -> infos.any { it.state in setOf(WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING, WorkInfo.State.BLOCKED) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private fun str(id: Int, vararg args: Any): String = getApplication<Application>().getString(id, *args)

    fun refresh(fullSync: Boolean = false) {
        SyncScheduler.enqueueManual(getApplication<Application>(), fullSync)
    }

    fun selectList(id: String) {
        app.session.currentListId = id
    }

    fun createList(name: String, householdId: String?) = run(R.string.err_create_list) {
        app.session.currentListId = app.lists.create(name, householdId)
    }

    fun addItem(
        name: String, quantity: Int, barcode: String?, storeId: String? = null, note: String? = null, category: String? = null
    ) = run(R.string.err_add_item) {
        val list = currentList.value ?: app.currentList.first() ?: error(str(R.string.need_list))
        app.shopping.add(list.id, name, quantity, barcode, storeId, note, category)
    }

    fun toggleBought(item: ShoppingItem, checked: Boolean) = run(R.string.err_update_item) {
        app.shopping.setBought(item.id, checked)
        val location = app.currentLocationId.value
        if (checked && location != null) app.recordCheckoff(location, item.name, item.barcode)
    }

    fun updateItem(id: String, name: String, quantity: Int, storeId: String?, note: String?, category: String?) = run(R.string.err_update_item) {
        app.shopping.update(id, name, quantity, storeId, note, category)
    }

    fun linkBarcode(id: String, barcode: String, product: de.lau5er.whatsthere.data.ProductInfo?) = run(R.string.err_update_item) {
        app.shopping.linkBarcode(id, barcode, product?.name, product?.category)
        _messages.send(product?.name?.let { str(R.string.linked_to, it) } ?: str(R.string.barcode_saved))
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

    fun commitDelete(id: String) = run(R.string.err_delete_item) {
        app.shopping.delete(id)
        hidden.value -= id
    }

    fun addBoughtItemToPantry(id: String, name: String) = run(R.string.err_move_to_pantry) {
        app.shopping.moveToPantry(id, requireHousehold())
        _messages.send(str(R.string.added_to_pantry, name))
    }

    fun finishShopping() = run(R.string.err_finish_shopping) {
        val list = currentList.value ?: return@run
        val count = app.shopping.moveBoughtToPantry(list.id, requireHousehold())
        _messages.send(if (count > 0) getApplication<Application>().resources.getQuantityString(R.plurals.moved_to_pantry, count, count) else str(R.string.nothing_to_move))
    }

    private suspend fun requireHousehold(): String =
        app.currentHousehold.first()?.id ?: error(str(R.string.need_household))

    private fun run(failure: Int, operation: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                operation()
                SyncScheduler.enqueueOneTime(getApplication<Application>())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.send(str(R.string.error_with_reason, str(failure), e.message ?: str(R.string.try_again_later)))
            }
        }
    }
}
