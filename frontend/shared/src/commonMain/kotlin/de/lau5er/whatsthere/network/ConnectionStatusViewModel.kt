package de.lau5er.whatsthere.network

import kotlin.time.Duration.Companion.seconds
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.lau5er.whatsthere.data.AppContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class ConnectionStatus {
    HIDDEN,
    CHECKING,
    OFFLINE,
    SERVER_UNAVAILABLE,
    ONLINE
}

// Whether the device has a network at all: now, and again on every change.
expect fun networkAvailability(): Flow<Boolean>

class ConnectionStatusViewModel : ViewModel() {
    private val sessionStore = AppContainer.instance.session
    private val apiFactory = AppContainer.instance.api
    private val _status = MutableStateFlow(ConnectionStatus.CHECKING)
    val status: StateFlow<ConnectionStatus> = _status
    val syncError: StateFlow<String?> = sessionStore.observeLastSyncError()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), sessionStore.lastSyncError)
    private var refreshJob: Job? = null
    private var hasNetwork = true

    init {
        viewModelScope.launch {
            networkAvailability().collect {
                hasNetwork = it
                refreshStatus()
            }
        }
        viewModelScope.launch {
            while (isActive) {
                delay(RECHECK_INTERVAL)
                refreshStatus()
            }
        }
    }

    // Always called on the main thread.
    private fun refreshStatus() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            if (!sessionStore.serverConfigured) {
                _status.value = ConnectionStatus.HIDDEN
                return@launch
            }
            if (!hasNetwork) {
                _status.value = ConnectionStatus.OFFLINE
                return@launch
            }

            _status.value = try {
                val response = apiFactory.healthApi().getHealth()
                if (response.isSuccessful) ConnectionStatus.ONLINE else ConnectionStatus.SERVER_UNAVAILABLE
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ConnectionStatus.SERVER_UNAVAILABLE
            }
        }
    }
}

private val RECHECK_INTERVAL = 30.seconds
