package de.lau5er.whatsthere.ui.history

import de.lau5er.whatsthere.network.isSuccessful

import de.lau5er.whatsthere.network.bodyOrNull

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.data.HistoryEntry
import de.lau5er.whatsthere.network.model.HistoryEventDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

sealed interface HistoryState {
    data object Loading : HistoryState
    data object Offline : HistoryState
    data class Loaded(val entries: List<HistoryEntry>) : HistoryState
}

// History lives on the server only (it is read, never edited), so this page needs a connection.
class HistoryViewModel : ViewModel() {
    private val app = AppContainer.instance
    private val _state = MutableStateFlow<HistoryState>(HistoryState.Loading)
    val state: StateFlow<HistoryState> = _state

    init { load() }

    fun load() = viewModelScope.launch {
        _state.value = HistoryState.Loading
        _state.value = try {
            val response = app.api.accountApi().getHistory(DAYS)
            val body = response.bodyOrNull()
            if (!response.isSuccessful || body == null) HistoryState.Offline
            else HistoryState.Loaded(body.map {
                HistoryEntry(it.kind == HistoryEventDto.Kind.bought, it.name, it.quantity, it.at, it.username)
            })
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            HistoryState.Offline
        }
    }

    companion object {
        const val DAYS = 90
    }
}
