package de.lau5er.whatsthere.ui.stores

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.lau5er.whatsthere.data.GeocodingRepository
import de.lau5er.whatsthere.data.StoreRepository
import de.lau5er.whatsthere.data.local.AppDatabase
import de.lau5er.whatsthere.network.ApiFactory
import de.lau5er.whatsthere.network.SessionStore
import de.lau5er.whatsthere.sync.SyncScheduler
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

class StoreViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = StoreRepository(AppDatabase.getInstance(application).storeDao())
    private val geocodingRepository = GeocodingRepository(
        ApiFactory(SessionStore(application.applicationContext))
    )
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    val stores = repository.observeStores()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    suspend fun autocompleteAddress(text: String) = geocodingRepository.autocomplete(text)

    fun addStore(name: String) {
        runOperation("Could not add store") {
            repository.addStore(name)
            SyncScheduler.enqueueOneTime(getApplication<Application>())
        }
    }

    fun updateStore(id: String, name: String) {
        runOperation("Could not update store") {
            repository.updateStore(id, name)
            SyncScheduler.enqueueOneTime(getApplication<Application>())
        }
    }

    fun deleteStore(id: String) {
        runOperation("Could not delete store") {
            repository.deleteStore(id)
            SyncScheduler.enqueueOneTime(getApplication<Application>())
        }
    }

    fun addLocation(
        storeId: String,
        name: String,
        latitude: Double,
        longitude: Double,
        radiusMeters: Int
    ) {
        runOperation("Could not add store location") {
            repository.addLocation(storeId, name, latitude, longitude, radiusMeters)
            SyncScheduler.enqueueOneTime(getApplication<Application>())
        }
    }

    fun updateLocation(
        id: String,
        name: String,
        latitude: Double,
        longitude: Double,
        radiusMeters: Int
    ) {
        runOperation("Could not update store location") {
            repository.updateLocation(id, name, latitude, longitude, radiusMeters)
            SyncScheduler.enqueueOneTime(getApplication<Application>())
        }
    }

    fun deleteLocation(id: String) {
        runOperation("Could not delete store location") {
            repository.deleteLocation(id)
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
