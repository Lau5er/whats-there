package de.lau5er.whatsthere.network

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class ConnectionStatus {
    HIDDEN,
    CHECKING,
    OFFLINE,
    SERVER_UNAVAILABLE,
    ONLINE
}

class ConnectionStatusViewModel(application: Application) : AndroidViewModel(application) {
    private val sessionStore = SessionStore(application.applicationContext)
    private val apiFactory = ApiFactory(sessionStore)
    private val connectivityManager =
        application.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val _status = MutableStateFlow(ConnectionStatus.CHECKING)
    val status: StateFlow<ConnectionStatus> = _status
    val syncError: StateFlow<String?> = sessionStore.observeLastSyncError()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), sessionStore.lastSyncError)
    private var refreshJob: Job? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            refreshStatus()
        }

        override fun onLost(network: Network) {
            refreshStatus()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            refreshStatus()
        }
    }

    init {
        connectivityManager.registerDefaultNetworkCallback(networkCallback)
        refreshStatus()
        viewModelScope.launch {
            while (isActive) {
                delay(30_000)
                refreshStatus()
            }
        }
    }

    private fun hasNetwork(): Boolean {
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    @Synchronized
    private fun refreshStatus() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            if (!sessionStore.serverConfigured) {
                _status.value = ConnectionStatus.HIDDEN
                return@launch
            }
            if (!hasNetwork()) {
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

    override fun onCleared() {
        connectivityManager.unregisterNetworkCallback(networkCallback)
        super.onCleared()
    }
}
