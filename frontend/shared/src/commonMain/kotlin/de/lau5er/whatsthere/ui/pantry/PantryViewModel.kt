package de.lau5er.whatsthere.ui.pantry

import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableStateFlow
import de.lau5er.whatsthere.ui.PendingDelete
import de.lau5er.whatsthere.R
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.data.local.HouseholdEntity
import de.lau5er.whatsthere.sync.SyncScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class PantryViewModel(application: Application) : AndroidViewModel(application) {
    private val app = AppContainer.get(application)
    private val hidden = MutableStateFlow(emptySet<String>())
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    val households: StateFlow<List<HouseholdEntity>> = app.db.householdDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val currentHousehold: StateFlow<HouseholdEntity?> = app.currentHousehold
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val items: StateFlow<List<PantryItem>> = app.currentHousehold
        .flatMapLatest { household -> household?.let { app.pantry.observeItems(it.id) } ?: flowOf(emptyList()) }
        .combine(hidden) { items, hiddenIds -> items.filterNot { it.id in hiddenIds } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val isSyncing: StateFlow<Boolean> = WorkManager.getInstance(application)
        .getWorkInfosForUniqueWorkFlow(SyncScheduler.MANUAL_WORK_NAME)
        .map { infos -> infos.any { it.state in setOf(WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING, WorkInfo.State.BLOCKED) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private fun str(id: Int, vararg args: Any): String = getApplication<Application>().getString(id, *args)

    fun refresh(fullSync: Boolean = false) {
        SyncScheduler.enqueueManual(getApplication<Application>(), fullSync)
    }

    fun selectHousehold(id: String) {
        app.session.currentHouseholdId = id
    }

    fun addItem(
        name: String, quantity: Int, barcode: String?, imageUrl: String? = null, storeId: String? = null,
        targetQuantity: Int? = null,
        location: String? = null
    ) = run(R.string.err_add_item) {
        app.pantry.add(requireHousehold(), name, quantity, barcode, imageUrl, storeId, targetQuantity, location)
    }

    fun updateQuantity(id: String, quantity: Int) = run(R.string.err_update_item) {
        app.pantry.updateQuantity(id, quantity)
    }

    fun updateItem(id: String, name: String, quantity: Int, storeId: String?, targetQuantity: Int?, location: String?) =
        run(R.string.err_update_item) { app.pantry.updateItem(id, name, quantity, storeId, targetQuantity, location) }

    fun linkBarcode(id: String, barcode: String, product: de.lau5er.whatsthere.data.ProductInfo?) = run(R.string.err_update_item) {
        app.pantry.linkBarcode(id, barcode, product?.name, product?.imageUrl)
        _messages.send(product?.name?.let { str(R.string.linked_to, it) } ?: str(R.string.barcode_saved))
    }

    suspend fun suggestNames(prefix: String): List<String> =
        if (prefix.isBlank()) emptyList() else app.db.shoppingListItemDao().suggestNames(prefix.trim())

    // Scan-to-consume: one less of the scanned product; returns what to show under the camera.
    suspend fun consume(barcode: String): String {
        val household = app.currentHousehold.first() ?: return str(R.string.need_household)
        val item = app.db.pantryItemDao().findByBarcode(household.id, barcode) ?: return str(R.string.consume_not_found)
        if (item.quantity == 0) return str(R.string.consume_empty, item.customName)
        app.pantry.updateQuantity(item.id, item.quantity - 1)
        SyncScheduler.enqueueOneTime(getApplication<Application>())
        return str(R.string.consumed, item.customName, item.quantity - 1)
    }

    // Deleting hides the item and offers "Undo"; the delete is only sent once that chance is gone.
    private val _pendingDeletes = Channel<PendingDelete>(Channel.BUFFERED)
    val pendingDeletes = _pendingDeletes.receiveAsFlow()

    fun deleteItem(item: PantryItem) {
        hidden.value += item.id
        _pendingDeletes.trySend(PendingDelete(item.id, item.name))
    }

    fun undoDelete(id: String) {
        hidden.value -= id
    }

    fun commitDelete(id: String) = run(R.string.err_delete_item) {
        app.pantry.deleteItem(id)
        hidden.value -= id
    }

    fun addToShoppingList(item: PantryItem, quantity: Int) = run(R.string.err_add_item) {
        val list = app.currentList.first() ?: error(str(R.string.need_list))
        app.pantry.addToShoppingList(item, quantity, list.id)
        _messages.send(str(R.string.added_to_list, item.name, list.name))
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
