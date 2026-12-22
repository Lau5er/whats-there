package de.lau5er.whatsthere.ui.households

import de.lau5er.whatsthere.data.CsvExport
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.lau5er.whatsthere.R
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.data.local.HouseholdEntity
import de.lau5er.whatsthere.data.local.HouseholdMemberEntity
import de.lau5er.whatsthere.data.local.ShoppingListEntity
import de.lau5er.whatsthere.network.AuthRepository
import de.lau5er.whatsthere.network.model.InviteResponse
import de.lau5er.whatsthere.sync.SyncScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HouseholdWithMembers(val household: HouseholdEntity, val members: List<HouseholdMemberEntity>)

data class Profile(val userId: String?, val username: String?, val isAdmin: Boolean)

class HouseholdsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = AppContainer.get(application)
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
        viewModelScope.launch { runCatching { AuthRepository(app.session, app.api).refreshProfile() } }
        SyncScheduler.enqueueOneTime(application) // members and lists as they are now
    }

    fun createHousehold(name: String) = online { app.households.create(name).getOrThrow() }
    fun join(code: String) = online { app.households.join(code).getOrThrow() }
    fun rename(id: String, name: String) = online { app.households.rename(id, name).getOrThrow() }
    fun leave(id: String) = online { app.households.leave(id).getOrThrow() }
    fun setRestockList(householdId: String, listId: String?) = online { app.households.setRestockList(householdId, listId).getOrThrow() }
    fun createInvite(id: String) = online(syncAfter = false) { invite.value = app.households.invite(id).getOrThrow() }
    fun changePassword(current: String, new: String) = online(syncAfter = false) {
        app.households.changePassword(current, new).getOrThrow()
        _messages.send(getApplication<Application>().getString(R.string.password_changed))
    }

    fun createList(name: String, householdId: String?) = offline { app.lists.create(name, householdId) }

    fun export(uri: android.net.Uri) = viewModelScope.launch {
        try {
            val csv = CsvExport.build(app.db)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                getApplication<Application>().contentResolver.openOutputStream(uri)?.use { it.write(csv.toByteArray()) }
            }
            _messages.send(getApplication<Application>().getString(R.string.export_done))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _messages.send(e.message ?: getApplication<Application>().getString(R.string.try_again_later))
        }
    }
    fun renameList(id: String, name: String) = offline { app.lists.rename(id, name) }
    fun shareList(id: String, householdId: String?) = offline { app.lists.share(id, householdId) }
    fun deleteList(id: String) = offline { app.lists.delete(id) }

    // Household changes alter what the server lets us see, so pull right away.
    private fun online(syncAfter: Boolean = true, action: suspend () -> Unit) = viewModelScope.launch {
        try {
            action()
            if (syncAfter) app.sync.sync()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _messages.send(e.message ?: getApplication<Application>().getString(R.string.try_again_later))
        }
    }

    private fun offline(action: suspend () -> Unit) = viewModelScope.launch {
        try {
            action()
            SyncScheduler.enqueueOneTime(getApplication<Application>())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _messages.send(e.message ?: getApplication<Application>().getString(R.string.try_again_later))
        }
    }
}
