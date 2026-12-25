package de.lau5er.whatsthere.ui.stores

import de.lau5er.whatsthere.data.resultOf
import de.lau5er.whatsthere.resources.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.data.GeocodingRepository
import de.lau5er.whatsthere.network.ApiFactory
import de.lau5er.whatsthere.network.SessionStore
import de.lau5er.whatsthere.sync.SyncScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

class StoreViewModel : ViewModel() {
    private val repository = AppContainer.instance.stores
    private val geocodingRepository = GeocodingRepository(
        AppContainer.instance.api
    )
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    val stores = repository.observeStores()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    suspend fun autocompleteAddress(text: String) = geocodingRepository.autocomplete(text)

    fun addStore(name: String) {
        runOperation(Res.string.err_store) {
            repository.addStore(name)
            SyncScheduler.enqueueOneTime()
        }
    }

    fun updateStore(id: String, name: String) {
        runOperation(Res.string.err_store) {
            repository.updateStore(id, name)
            SyncScheduler.enqueueOneTime()
        }
    }

    fun deleteStore(id: String) {
        runOperation(Res.string.err_store) {
            repository.deleteStore(id)
            SyncScheduler.enqueueOneTime()
        }
    }

    fun addLocation(
        storeId: String,
        name: String,
        latitude: Double,
        longitude: Double,
        radiusMeters: Int
    ) {
        runOperation(Res.string.err_location) {
            repository.addLocation(storeId, name, latitude, longitude, radiusMeters)
            SyncScheduler.enqueueOneTime()
        }
    }

    fun updateLocation(
        id: String,
        name: String,
        latitude: Double,
        longitude: Double,
        radiusMeters: Int
    ) {
        runOperation(Res.string.err_location) {
            repository.updateLocation(id, name, latitude, longitude, radiusMeters)
            SyncScheduler.enqueueOneTime()
        }
    }

    fun deleteLocation(id: String) {
        runOperation(Res.string.err_location) {
            repository.deleteLocation(id)
            SyncScheduler.enqueueOneTime()
        }
    }

    private fun runOperation(
        failure: StringResource,
        operation: suspend () -> Unit
    ) {
        viewModelScope.launch {
            resultOf {
                operation()
            }.onFailure { e ->
                _messages.send(run {
                    getString(Res.string.error_with_reason, getString(failure), e.message ?: getString(Res.string.try_again_later))
                })
            }
        }
    }
}
