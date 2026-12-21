package de.lau5er.whatsthere.ui.stores

import de.lau5er.whatsthere.R
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.lau5er.whatsthere.data.GeocodingRepository
import de.lau5er.whatsthere.data.AppContainer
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
    private val repository = AppContainer.get(application).stores
    private val geocodingRepository = GeocodingRepository(
        ApiFactory(SessionStore(application.applicationContext))
    )
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    val stores = repository.observeStores()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    suspend fun autocompleteAddress(text: String) = geocodingRepository.autocomplete(text)

    fun addStore(name: String) {
        runOperation(R.string.err_store) {
            repository.addStore(name)
            SyncScheduler.enqueueOneTime(getApplication<Application>())
        }
    }

    fun updateStore(id: String, name: String) {
        runOperation(R.string.err_store) {
            repository.updateStore(id, name)
            SyncScheduler.enqueueOneTime(getApplication<Application>())
        }
    }

    fun deleteStore(id: String) {
        runOperation(R.string.err_store) {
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
        runOperation(R.string.err_location) {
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
        runOperation(R.string.err_location) {
            repository.updateLocation(id, name, latitude, longitude, radiusMeters)
            SyncScheduler.enqueueOneTime(getApplication<Application>())
        }
    }

    fun deleteLocation(id: String) {
        runOperation(R.string.err_location) {
            repository.deleteLocation(id)
            SyncScheduler.enqueueOneTime(getApplication<Application>())
        }
    }

    private fun runOperation(
        failure: Int,
        operation: suspend () -> Unit
    ) {
        viewModelScope.launch {
            try {
                operation()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.send(getApplication<Application>().run {
                    getString(R.string.error_with_reason, getString(failure), e.message ?: getString(R.string.try_again_later))
                })
            }
        }
    }
}
