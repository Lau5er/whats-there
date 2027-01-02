package de.lau5er.whatsthere.ui.pantry

import de.lau5er.whatsthere.ui.userMessage
import de.lau5er.whatsthere.data.resultOf
import de.lau5er.whatsthere.resources.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.data.local.HouseholdEntity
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
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalCoroutinesApi::class)
class PantryViewModel : ViewModel() {
    private val app = AppContainer.instance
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

    val groupedByLocation = MutableStateFlow(app.session.pantryGroupedByLocation)
    val sort = MutableStateFlow(PantrySort.entries.firstOrNull { it.name == app.session.pantrySort } ?: PantrySort.Name)

    fun setGroupedByLocation(grouped: Boolean) {
        groupedByLocation.value = grouped
        app.session.pantryGroupedByLocation = grouped
    }

    fun setSort(value: PantrySort) {
        sort.value = value
        app.session.pantrySort = value.name
    }

    val isSyncing: StateFlow<Boolean> = SyncScheduler.isManualSyncRunning
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private suspend fun str(id: StringResource, vararg args: Any): String = getString(id, *args)

    fun refresh(fullSync: Boolean = false) {
        SyncScheduler.enqueueManual(fullSync)
    }

    fun selectHousehold(id: String) {
        app.session.currentHouseholdId = id
    }

    fun addItem(
        name: String, quantity: Int, barcode: String?, imageUrl: String? = null, storeId: String? = null,
        targetQuantity: Int? = null,
        location: String? = null,
        groupName: String? = null
    ) = run(Res.string.err_add_item) {
        app.pantry.add(requireHousehold(), name, quantity, barcode, imageUrl, storeId, targetQuantity, location, groupName)
    }

    fun updateQuantity(id: String, quantity: Int) = run(Res.string.err_update_item) {
        app.pantry.updateQuantity(id, quantity)
    }

    fun updateItem(
        id: String, name: String, quantity: Int, storeId: String?, targetQuantity: Int?, location: String?, groupName: String?
    ) = run(Res.string.err_update_item) { app.pantry.updateItem(id, name, quantity, storeId, targetQuantity, location, groupName) }

    fun linkBarcode(id: String, barcode: String, product: de.lau5er.whatsthere.data.ProductInfo?) = run(Res.string.err_update_item) {
        app.pantry.linkBarcode(id, barcode, product?.name, product?.imageUrl)
        _messages.send(product?.name?.let { str(Res.string.linked_to, it) } ?: str(Res.string.barcode_saved))
    }

    // Uploads the photo and shows it on the item; the new picture's URL, or why it failed.
    suspend fun addPhoto(item: PantryItem, jpeg: ByteArray): Result<String> = resultOf {
        app.api.uploadPhoto(requireHousehold(), jpeg).also {
            app.pantry.setImageUrl(item.id, it)
            SyncScheduler.enqueueOneTime()
        }
    }

    fun removePhoto(item: PantryItem) = run(Res.string.err_update_item) { app.pantry.setImageUrl(item.id, null) }

    suspend fun suggestNames(prefix: String): List<String> =
        if (prefix.isBlank()) emptyList() else app.db.shoppingListItemDao().suggestNames(prefix.trim())

    fun renameGroup(group: PantryItem, name: String) =
        run(Res.string.err_update_item) { app.pantry.renameGroup(group.alternatives, name) }

    suspend fun suggestGroups(typed: String): List<String> {
        val household = app.currentHousehold.first() ?: return emptyList()
        return suggestGroups(app.pantry.observeItems(household.id).first(), typed)
    }

    // Scan-to-consume: one less of the scanned product; returns what to show under the camera.
    suspend fun consume(barcode: String): String {
        val household = app.currentHousehold.first() ?: return str(Res.string.need_household)
        val item = app.db.pantryItemDao().findByBarcode(household.id, barcode) ?: return str(Res.string.consume_not_found)
        if (item.quantity == 0) return str(Res.string.consume_empty, item.customName)
        app.pantry.updateQuantity(item.id, item.quantity - 1)
        SyncScheduler.enqueueOneTime()
        return str(Res.string.consumed, item.customName, item.quantity - 1)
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

    fun commitDelete(id: String) = run(Res.string.err_delete_item) {
        app.pantry.deleteItem(id)
        hidden.value -= id
    }

    fun addToShoppingList(item: PantryItem, quantity: Int) = run(Res.string.err_add_item) {
        val list = app.currentList.first() ?: error(str(Res.string.need_list))
        app.pantry.addToShoppingList(item, quantity, list.id)
        _messages.send(str(Res.string.added_to_list, item.name, list.name))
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
