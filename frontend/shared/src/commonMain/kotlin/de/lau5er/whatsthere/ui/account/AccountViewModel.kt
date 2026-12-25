package de.lau5er.whatsthere.ui.account

import de.lau5er.whatsthere.network.AuthRepository
import de.lau5er.whatsthere.data.orThrow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.data.CsvExport
import de.lau5er.whatsthere.data.resultOf
import de.lau5er.whatsthere.resources.Res
import de.lau5er.whatsthere.resources.export_done
import de.lau5er.whatsthere.resources.password_changed
import de.lau5er.whatsthere.resources.try_again_later
import de.lau5er.whatsthere.sync.SyncScheduler
import de.lau5er.whatsthere.ui.FileTarget
import de.lau5er.whatsthere.ui.households.Profile
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

// The signed-in user's own things: password, their data, a full resync.
class AccountViewModel : ViewModel() {
    private val app = AppContainer.instance
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    val profile: StateFlow<Profile> = app.session.observeSelection()
        .map { Profile(app.session.userId, app.session.username, app.session.isAdmin) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), Profile(null, null, false))

    val isSyncing: StateFlow<Boolean> = SyncScheduler.isManualSyncRunning
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    // The server signs out every device on a password change, this one too: sign in again right away,
    // or the app would drop the session (and unsynced changes) when its access token runs out.
    fun changePassword(current: String, new: String) = report(Res.string.password_changed) {
        app.households.changePassword(current, new).orThrow()
        val username = checkNotNull(app.session.username) { "Not signed in" }
        AuthRepository(app.session, app.api).login(username, new).orThrow()
    }

    fun export(target: FileTarget) = report(Res.string.export_done) {
        target.write(CsvExport.build(app.db).encodeToByteArray())
    }

    // Needs the server; [onSignedOut] then clears this device like a normal logout.
    fun signOutEverywhere(onSignedOut: () -> Unit) = viewModelScope.launch {
        AuthRepository(app.session, app.api).signOutEverywhere()
            .onSuccess { onSignedOut() }
            .onFailure { _messages.send(getString(Res.string.try_again_later)) }
    }

    // Throws away the local copy of everything and loads it again from the server.
    fun fullSync() = SyncScheduler.enqueueManual(fullSync = true)

    private fun report(done: StringResource, action: suspend () -> Unit) = viewModelScope.launch {
        resultOf { action() }
            .onSuccess { _messages.send(getString(done)) }
            .onFailure { _messages.send(it.message ?: getString(Res.string.try_again_later)) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
