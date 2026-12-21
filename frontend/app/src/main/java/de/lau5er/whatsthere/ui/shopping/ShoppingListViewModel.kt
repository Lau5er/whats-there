package de.lau5er.whatsthere.ui.shopping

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
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val isSyncing: StateFlow<Boolean> = WorkManager.getInstance(application)
        .getWorkInfosForUniqueWorkFlow(SyncScheduler.MANUAL_WORK_NAME)
        .map { infos -> infos.any { it.state in setOf(WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING, WorkInfo.State.BLOCKED) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    fun refresh(fullSync: Boolean = false) {
        SyncScheduler.enqueueManual(getApplication<Application>(), fullSync)
    }

    fun selectList(id: String) {
        app.session.currentListId = id
    }

    fun createList(name: String, householdId: String?) = run("Could not create list") {
        app.session.currentListId = app.lists.create(name, householdId)
    }

    fun addItem(name: String, quantity: Int, barcode: String?, storeId: String? = null) = run("Could not add shopping item") {
        val list = currentList.value ?: app.currentList.first() ?: error("Create a shopping list first.")
        app.shopping.add(list.id, name, quantity, barcode, storeId)
    }

    fun toggleBought(item: ShoppingItem, checked: Boolean) = run("Could not update shopping item") {
        app.shopping.setBought(item.id, checked)
        val location = app.currentLocationId.value
        if (checked && location != null) app.recordCheckoff(location, item.name, item.barcode)
    }

    fun updateItem(id: String, name: String, quantity: Int, storeId: String?) = run("Could not update shopping item") {
        app.shopping.update(id, name, quantity, storeId)
    }

    fun deleteItem(id: String) = run("Could not delete shopping item") {
        app.shopping.delete(id)
    }

    fun addBoughtItemToPantry(id: String, name: String) = run("Could not add $name to pantry") {
        app.shopping.moveToPantry(id, requireHousehold())
        _messages.send("$name added to pantry")
    }

    fun finishShopping() = run("Could not finish shopping") {
        val list = currentList.value ?: return@run
        val count = app.shopping.moveBoughtToPantry(list.id, requireHousehold())
        _messages.send(if (count > 0) "$count ${if (count == 1) "item" else "items"} moved to pantry" else "There are no checked items to move")
    }

    private suspend fun requireHousehold(): String =
        app.currentHousehold.first()?.id ?: error("Join or create a household to use the pantry.")

    private fun run(failureMessage: String, operation: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                operation()
                SyncScheduler.enqueueOneTime(getApplication<Application>())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.send("$failureMessage: ${e.message ?: "Please try again."}")
            }
        }
    }
}
