package de.lau5er.whatsthere.ui.admin

import de.lau5er.whatsthere.ui.userMessage
import de.lau5er.whatsthere.data.orThrow
import de.lau5er.whatsthere.network.model.InviteResponse
import de.lau5er.whatsthere.network.model.FailedLoginDto
import de.lau5er.whatsthere.data.resultOf
import de.lau5er.whatsthere.resources.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.network.model.AdminHouseholdDto
import de.lau5er.whatsthere.network.model.AdminUserDto
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString

// Admin data is online-only and reloaded after every change.
class AdminViewModel : ViewModel() {
    private val app = AppContainer.instance
    private val repo = app.households
    val serverUrl: String get() = app.session.serverUrl
    val ownUserId: String? get() = app.session.userId
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    val users = MutableStateFlow<List<AdminUserDto>>(emptyList())
    val households = MutableStateFlow<List<AdminHouseholdDto>>(emptyList())
    val failedLogins = MutableStateFlow<List<FailedLoginDto>>(emptyList())
    // Invite created by the admin for a household; shown once.
    val invite = MutableStateFlow<InviteResponse?>(null)

    init {
        reload()
    }

    fun reload() = launch {
        users.value = repo.users().getOrThrow()
        households.value = repo.allHouseholds().getOrThrow()
        // Older servers don't record failed logins: show none instead of an error.
        failedLogins.value = repo.failedLogins().getOrDefault(emptyList())
        app.markSecurityAlertsSeen() // the admin is looking at them now
    }

    fun createUser(username: String, password: String, isAdmin: Boolean, householdId: String?) = launch {
        repo.createUser(username, password, isAdmin, householdId).orThrow()
        reload()
    }

    fun deleteUser(id: String) = launch {
        repo.deleteUser(id).getOrThrow()
        reload()
    }

    fun unlock(id: String) = launch {
        repo.unlockUser(id).getOrThrow()
        reload()
    }

    fun setAdmin(id: String, isAdmin: Boolean) = launch {
        repo.setAdmin(id, isAdmin).getOrThrow()
        reload()
    }

    fun resetPassword(id: String, password: String) = launch { repo.resetPassword(id, password).getOrThrow() }

    fun removeMember(householdId: String, userId: String) = launch {
        repo.removeMember(householdId, userId).getOrThrow()
        reload()
    }

    fun createInvite(householdId: String) = launch { invite.value = repo.invite(householdId).getOrThrow() }

    private fun launch(action: suspend () -> Unit) = viewModelScope.launch {
        resultOf {
            action()
        }.onFailure { e ->
            _messages.send(e.userMessage())
        }
    }
}
