package de.lau5er.whatsthere.ui.pantry

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.lau5er.whatsthere.data.local.AppDatabase
import de.lau5er.whatsthere.sync.SyncScheduler
import androidx.work.WorkInfo
import androidx.work.WorkManager
import de.lau5er.whatsthere.data.ShoppingListRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PantryViewModel(application: Application) : AndroidViewModel(application) {

    private val pantryDao = AppDatabase.getInstance(application).pantryItemDao()
    private val shoppingListDao = AppDatabase.getInstance(application).shoppingListItemDao()

    private val repository = PantryRepository(
        pantryDao,
        ShoppingListRepository(shoppingListDao)
    )
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    val items: StateFlow<List<PantryItem>> = repository.observeItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val activeWorkStates = setOf(
        WorkInfo.State.ENQUEUED,
        WorkInfo.State.RUNNING,
        WorkInfo.State.BLOCKED
    )

    val isSyncing: StateFlow<Boolean> = WorkManager.getInstance(application)
        .getWorkInfosForUniqueWorkFlow(SyncScheduler.MANUAL_WORK_NAME)
        .map { infos -> infos.any { it.state in activeWorkStates } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    fun refresh(fullSync: Boolean = false) {
        SyncScheduler.enqueueManual(getApplication<Application>(), fullSync)
    }

    fun addItem(
        name: String,
        quantity: Int,
        barcode: String?,
        expiryDate: Long?,
        brand: String? = null,
        imageUrl: String? = null,
        storeId: String? = null
    ) {
        runOperation("Could not add pantry item") {
            repository.add(name, quantity, barcode, expiryDate, brand, imageUrl, storeId)
            SyncScheduler.enqueueOneTime(getApplication<Application>())
        }
    }

    fun updateQuantity(id: String, quantity: Int) {
        runOperation("Could not update quantity") {
            repository.updateQuantity(id, quantity)
            SyncScheduler.enqueueOneTime(getApplication<Application>())
        }
    }

    fun updateItem(
        id: String,
        name: String,
        quantity: Int,
        expiryDate: Long?,
        storeId: String?
    ) {
        runOperation("Could not update pantry item") {
            repository.updateItem(id, name, quantity, expiryDate, storeId)
            SyncScheduler.enqueueOneTime(getApplication<Application>())
        }
    }

    fun deleteItem(id: String) {
        runOperation("Could not delete pantry item") {
            repository.deleteItem(id)
            SyncScheduler.enqueueOneTime(getApplication<Application>())
        }
    }

    fun addToShoppingList(item: PantryItem, quantity: Int) {
        runOperation("Could not add item to shopping list") {
            repository.addToShoppingList(item, quantity)
            SyncScheduler.enqueueOneTime(getApplication<Application>())
        }
    }

    private fun runOperation(
        failureMessage: String,
        operation: suspend () -> Unit
    ) {
        viewModelScope.launch {
            try {
                operation()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.send("$failureMessage: ${e.message ?: "Please try again."}")
            }
        }
    }
}