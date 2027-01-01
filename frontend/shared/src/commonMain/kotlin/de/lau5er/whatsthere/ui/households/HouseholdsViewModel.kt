package de.lau5er.whatsthere.ui.households

import de.lau5er.whatsthere.ui.userMessage
import de.lau5er.whatsthere.data.orThrow
import de.lau5er.whatsthere.data.panelSetupBody
import de.lau5er.whatsthere.data.sendToPanel
import de.lau5er.whatsthere.data.resultOf
import de.lau5er.whatsthere.resources.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.data.local.HouseholdEntity
import de.lau5er.whatsthere.data.local.HouseholdMemberEntity
import de.lau5er.whatsthere.data.local.ShoppingListEntity
import de.lau5er.whatsthere.network.AuthRepository
import de.lau5er.whatsthere.network.model.CreateInviteRequest
import de.lau5er.whatsthere.network.model.InviteResponse
import de.lau5er.whatsthere.sync.SyncScheduler
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString

data class HouseholdWithMembers(val household: HouseholdEntity, val members: List<HouseholdMemberEntity>)

data class Profile(val userId: String?, val username: String?, val isAdmin: Boolean)

class HouseholdsViewModel : ViewModel() {
    private val app = AppContainer.instance
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    val households: StateFlow<List<HouseholdWithMembers>> =
        combine(app.db.householdDao().observeAll(), app.db.householdDao().observeMembers()) { households, members ->
            households.map { h -> HouseholdWithMembers(h, members.filter { it.householdId == h.id }) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val lists: StateFlow<List<ShoppingListEntity>> = app.lists.observeLists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val profile: StateFlow<Profile> = app.session.observeSelection()
        .map { Profile(app.session.userId, app.session.username, app.session.isAdmin) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Profile(null, null, false))

    val serverUrl: String get() = app.session.serverUrl

    // Code from an invite link the app was opened with; the screen opens "join" with it.
    val inviteCodeFromLink: String? = app.pendingInvite.value?.code.also { app.pendingInvite.value = null }

    // Shown once in a dialog; the server only keeps a hash.
    val invite = MutableStateFlow<InviteResponse?>(null)

    init {
        viewModelScope.launch { resultOf { app.auth.refreshProfile() } }
        SyncScheduler.enqueueOneTime() // members and lists as they are now
    }

    fun createHousehold(name: String) = online { app.households.create(name).orThrow() }
    fun join(code: String) = online { app.households.join(code).orThrow() }
    fun rename(id: String, name: String) = online { app.households.rename(id, name).orThrow() }
    fun leave(id: String) = online { app.households.leave(id).orThrow() }
    fun setRestockList(householdId: String, listId: String?) = online { app.households.setRestockList(householdId, listId).orThrow() }
    fun createInvite(id: String) = online(syncAfter = false) { invite.value = app.households.invite(id).getOrThrow() }

    // The invite first: in the panel's Wi-Fi the server may be out of reach.
    fun setUpPanel(householdId: String, code: String, ssid: String, wifiPassword: String) = online(syncAfter = false) {
        val invite = app.households.invite(householdId, CreateInviteRequest(expiresInHours = 1)).getOrThrow()
        val sent = resultOf { sendToPanel(code, panelSetupBody(ssid, wifiPassword, serverUrl, invite.code)) }
        _messages.send(getString(if (sent.isSuccess) Res.string.panel_sent else Res.string.panel_not_reached))
    }

    fun createList(name: String, householdId: String?) = offline { app.lists.create(name, householdId) }

    fun renameList(id: String, name: String) = offline { app.lists.rename(id, name) }
    fun shareList(id: String, householdId: String?) = offline { app.lists.share(id, householdId) }
    fun deleteList(id: String) = offline { app.lists.delete(id) }

    fun localNetworkDenied() {
        viewModelScope.launch { _messages.send(getString(Res.string.local_network_required)) }
    }

    // Household changes alter what the server lets us see, so pull right away.
    private fun online(syncAfter: Boolean = true, action: suspend () -> Unit) = viewModelScope.launch {
        resultOf {
            action()
            if (syncAfter) app.sync.sync()
        }.onFailure { e ->
            _messages.send(e.userMessage())
        }
    }

    private fun offline(action: suspend () -> Unit) = viewModelScope.launch {
        resultOf {
            action()
            SyncScheduler.enqueueOneTime()
        }.onFailure { e ->
            _messages.send(e.userMessage())
        }
    }
}
