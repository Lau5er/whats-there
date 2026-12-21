package de.lau5er.whatsthere.ui.pantry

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
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    val households: StateFlow<List<HouseholdEntity>> = app.db.householdDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val currentHousehold: StateFlow<HouseholdEntity?> = app.currentHousehold
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val items: StateFlow<List<PantryItem>> = app.currentHousehold
        .flatMapLatest { household -> household?.let { app.pantry.observeItems(it.id) } ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val isSyncing: StateFlow<Boolean> = WorkManager.getInstance(application)
        .getWorkInfosForUniqueWorkFlow(SyncScheduler.MANUAL_WORK_NAME)
        .map { infos -> infos.any { it.state in setOf(WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING, WorkInfo.State.BLOCKED) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    fun refresh(fullSync: Boolean = false) {
        SyncScheduler.enqueueManual(getApplication<Application>(), fullSync)
    }

    fun selectHousehold(id: String) {
        app.session.currentHouseholdId = id
    }

    fun addItem(
        name: String, quantity: Int, barcode: String?, expiryDate: Long?, imageUrl: String? = null, storeId: String? = null
    ) = run("Could not add pantry item") {
        app.pantry.add(requireHousehold(), name, quantity, barcode, expiryDate, imageUrl, storeId)
    }

    fun updateQuantity(id: String, quantity: Int) = run("Could not update quantity") {
        app.pantry.updateQuantity(id, quantity)
    }

    fun updateItem(id: String, name: String, quantity: Int, expiryDate: Long?, storeId: String?) =
        run("Could not update pantry item") { app.pantry.updateItem(id, name, quantity, expiryDate, storeId) }

    fun deleteItem(id: String) = run("Could not delete pantry item") {
        app.pantry.deleteItem(id)
    }

    fun addToShoppingList(item: PantryItem, quantity: Int) = run("Could not add item to shopping list") {
        val list = app.currentList.first() ?: error("Create a shopping list first.")
        app.pantry.addToShoppingList(item, quantity, list.id)
        _messages.send("${item.name} added to ${list.name}")
    }

    private suspend fun requireHousehold(): String =
        app.currentHousehold.first()?.id ?: error("Join or create a household first.")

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
