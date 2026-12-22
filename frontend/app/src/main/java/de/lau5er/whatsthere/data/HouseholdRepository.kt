package de.lau5er.whatsthere.data

import de.lau5er.whatsthere.network.ApiFactory
import de.lau5er.whatsthere.network.SessionStore
import de.lau5er.whatsthere.network.infrastructure.Serializer
import de.lau5er.whatsthere.network.model.AdminHouseholdDto
import de.lau5er.whatsthere.network.model.AdminUserDto
import de.lau5er.whatsthere.network.model.ChangePasswordRequest
import de.lau5er.whatsthere.network.model.CreateInviteRequest
import de.lau5er.whatsthere.network.model.CreateUserRequest
import de.lau5er.whatsthere.network.model.ErrorResponse
import de.lau5er.whatsthere.network.model.HouseholdDto
import de.lau5er.whatsthere.network.model.HouseholdNameRequest
import de.lau5er.whatsthere.network.model.InviteResponse
import de.lau5er.whatsthere.network.model.JoinHouseholdRequest
import de.lau5er.whatsthere.network.model.ResetPasswordRequest
import de.lau5er.whatsthere.network.model.RestockListRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.Response

// Household and admin actions need the server (no offline queue): they change who sees what.
class HouseholdRepository(private val api: ApiFactory, private val session: SessionStore) {

    suspend fun create(name: String): Result<HouseholdDto> = call { api.householdsApi().createHousehold(HouseholdNameRequest(name.trim())) }
    suspend fun join(code: String): Result<HouseholdDto> = call { api.householdsApi().joinHousehold(JoinHouseholdRequest(code.trim())) }
    suspend fun rename(id: String, name: String): Result<HouseholdDto> =
        call { api.householdsApi().renameHousehold(id.uuid(), HouseholdNameRequest(name.trim())) }
    suspend fun setRestockList(householdId: String, listId: String?): Result<HouseholdDto> =
        call { api.householdsApi().setRestockList(householdId.uuid(), RestockListRequest(listId?.uuid())) }
    suspend fun invite(id: String): Result<InviteResponse> = call { api.householdsApi().createInvite(id.uuid(), CreateInviteRequest()) }
    suspend fun leave(id: String): Result<Unit> =
        call { api.householdsApi().removeMember(id.uuid(), (session.userId ?: error("Not logged in")).uuid()) }
    suspend fun removeMember(householdId: String, userId: String): Result<Unit> =
        call { api.householdsApi().removeMember(householdId.uuid(), userId.uuid()) }
    suspend fun changePassword(current: String, new: String): Result<Unit> =
        call { api.accountApi().changePassword(ChangePasswordRequest(current, new)) }

    suspend fun users(): Result<List<AdminUserDto>> = call { api.adminApi().listUsers() }
    suspend fun allHouseholds(): Result<List<AdminHouseholdDto>> = call { api.adminApi().listHouseholds() }
    suspend fun createUser(username: String, password: String, isAdmin: Boolean, householdId: String?): Result<AdminUserDto> =
        call { api.adminApi().createUser(CreateUserRequest(username.trim(), password, isAdmin, householdId?.uuid())) }
    suspend fun deleteUser(id: String): Result<Unit> = call { api.adminApi().deleteUser(id.uuid()) }
    suspend fun resetPassword(id: String, password: String): Result<Unit> =
        call { api.adminApi().resetPassword(id.uuid(), ResetPasswordRequest(password)) }

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> call(request: suspend () -> Response<T>): Result<T> = withContext(Dispatchers.IO) {
        try {
            val response = request()
            if (response.isSuccessful) Result.success(response.body() ?: Unit as T)
            else Result.failure(IllegalStateException(errorMessage(response)))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun errorMessage(response: Response<*>): String {
        val title = runCatching {
            Serializer.kotlinxSerializationJson.decodeFromString(ErrorResponse.serializer(), response.errorBody()!!.string()).title
        }.getOrNull()
        return title ?: when (response.code()) {
            403 -> "Only admins can do that"
            404 -> "Not found or not allowed"
            else -> "Request failed: HTTP ${response.code()}"
        }
    }
}
