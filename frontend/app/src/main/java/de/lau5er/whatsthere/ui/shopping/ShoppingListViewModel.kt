package de.lau5er.whatsthere.ui.shopping

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.lau5er.whatsthere.data.SyncRepository
import de.lau5er.whatsthere.data.ShoppingListRepository
import de.lau5er.whatsthere.data.local.AppDatabase
import de.lau5er.whatsthere.network.ApiFactory
import de.lau5er.whatsthere.network.SessionStore
import de.lau5er.whatsthere.sync.SyncScheduler
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.receiveAsFlow
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ShoppingListViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    private val sessionStore = SessionStore(application.applicationContext)
    private val repository = ShoppingListRepository(
        database.shoppingListItemDao()
    )
    private val syncRepository = SyncRepository(
        database = database,
        shoppingDao = database.shoppingListItemDao(),
        pantryDao = database.pantryItemDao(),
        storeDao = database.storeDao(),
        sessionStore = sessionStore,
        apiFactory = ApiFactory(sessionStore)
    )
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    val items: StateFlow<List<ShoppingItem>> = repository.observeItems()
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

    fun addItem(name: String, quantity: Int, barcode: String?, storeId: String? = null) {
        runOperation("Could not add shopping item") {
            repository.add(name, quantity, barcode, storeId)
            SyncScheduler.enqueueOneTime(getApplication<Application>())
        }
    }

    fun toggleBought(id: String, checked: Boolean) {
        runOperation("Could not update shopping item") {
            repository.setBought(id, checked)
            SyncScheduler.enqueueOneTime(getApplication<Application>())
        }
    }

    fun updateItem(id: String, name: String, quantity: Int, storeId: String?) {
        runOperation("Could not update shopping item") {
            repository.update(id, name, quantity, storeId)
            SyncScheduler.enqueueOneTime(getApplication<Application>())
        }
    }

    fun addBoughtItemToPantry(id: String, name: String) {
        viewModelScope.launch {
            syncRepository.moveToPantry(id, expiryDate = null).fold(
                onSuccess = {
                    SyncScheduler.enqueueOneTime(getApplication<Application>())
                    _messages.send("$name added to pantry")
                },
                onFailure = {
                    _messages.send("Could not add $name to pantry: ${it.message ?: "unknown error"}")
                }
            )
        }
    }

    fun finishShopping() {
        viewModelScope.launch {
            syncRepository.moveBoughtItemsToPantry().fold(
                onSuccess = { count ->
                    if (count > 0) {
                        SyncScheduler.enqueueOneTime(getApplication<Application>())
                        _messages.send("$count ${if (count == 1) "item moved" else "items moved"} to pantry")
                    } else {
                        _messages.send("There are no checked items to move")
                    }
                },
                onFailure = {
                    _messages.send("Could not finish shopping: ${it.message ?: "unknown error"}")
                }
            )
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
