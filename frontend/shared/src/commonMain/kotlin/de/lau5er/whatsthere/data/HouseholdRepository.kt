package de.lau5er.whatsthere.data

import de.lau5er.whatsthere.resources.err_request_failed
import de.lau5er.whatsthere.resources.err_not_found
import de.lau5er.whatsthere.resources.err_forbidden
import de.lau5er.whatsthere.resources.Res
import org.jetbrains.compose.resources.getString
import de.lau5er.whatsthere.network.model.SetAdminRequest
import de.lau5er.whatsthere.ioDispatcher
import io.ktor.http.HttpStatusCode
import de.lau5er.whatsthere.network.code

import de.lau5er.whatsthere.network.isSuccessful

import de.lau5er.whatsthere.network.errorText

import de.lau5er.whatsthere.network.ApiFactory
import de.lau5er.whatsthere.network.SessionStore
import de.lau5er.whatsthere.network.ApiJson
import de.lau5er.whatsthere.network.model.AdminHouseholdDto
import de.lau5er.whatsthere.network.model.AdminUserDto
import de.lau5er.whatsthere.network.model.ChangePasswordRequest
import de.lau5er.whatsthere.network.model.CreateInviteRequest
import de.lau5er.whatsthere.network.model.CreateUserRequest
import de.lau5er.whatsthere.network.model.ErrorResponse
import de.lau5er.whatsthere.network.model.FailedLoginDto
import de.lau5er.whatsthere.network.model.HouseholdDto
import de.lau5er.whatsthere.network.model.HouseholdNameRequest
import de.lau5er.whatsthere.network.model.InviteResponse
import de.lau5er.whatsthere.network.model.JoinHouseholdRequest
import de.lau5er.whatsthere.network.model.ResetPasswordRequest
import de.lau5er.whatsthere.network.model.RestockListRequest
import kotlinx.coroutines.withContext
import de.lau5er.whatsthere.network.infrastructure.HttpResponse

// Household and admin actions need the server (no offline queue): they change who sees what.
class HouseholdRepository(private val api: ApiFactory, private val session: SessionStore) {

    suspend fun create(name: String): Result<HouseholdDto> = call { api.householdsApi().createHousehold(HouseholdNameRequest(name.trim())) }
    suspend fun join(code: String): Result<HouseholdDto> = call { api.householdsApi().joinHousehold(JoinHouseholdRequest(code.trim())) }
    suspend fun rename(id: String, name: String): Result<HouseholdDto> =
        call { api.householdsApi().renameHousehold(id, HouseholdNameRequest(name.trim())) }
    suspend fun setRestockList(householdId: String, listId: String?): Result<HouseholdDto> =
        call { api.householdsApi().setRestockList(householdId, RestockListRequest(listId)) }
    suspend fun invite(id: String, request: CreateInviteRequest = CreateInviteRequest()): Result<InviteResponse> =
        call { api.householdsApi().createInvite(id, request) }
    suspend fun leave(id: String): Result<Unit> =
        call { api.householdsApi().removeMember(id, (session.userId ?: error("Not logged in"))) }
    suspend fun removeMember(householdId: String, userId: String): Result<Unit> =
        call { api.householdsApi().removeMember(householdId, userId) }
    suspend fun changePassword(current: String, new: String): Result<Unit> =
        call { api.accountApi().changePassword(ChangePasswordRequest(current, new)) }

    suspend fun users(): Result<List<AdminUserDto>> = call { api.adminApi().listUsers() }
    suspend fun failedLogins(): Result<List<FailedLoginDto>> = call { api.adminApi().listFailedLogins() }
    suspend fun allHouseholds(): Result<List<AdminHouseholdDto>> = call { api.adminApi().listHouseholds() }
    suspend fun createUser(username: String, password: String, isAdmin: Boolean, householdId: String?): Result<AdminUserDto> =
        call { api.adminApi().createUser(CreateUserRequest(username.trim(), password, isAdmin, householdId)) }
    suspend fun deleteUser(id: String): Result<Unit> = call { api.adminApi().deleteUser(id) }
    suspend fun resetPassword(id: String, password: String): Result<Unit> =
        call { api.adminApi().resetPassword(id, ResetPasswordRequest(password)) }

    suspend fun unlockUser(id: String): Result<Unit> = call { api.adminApi().unlockUser(id) }

    suspend fun setAdmin(id: String, isAdmin: Boolean): Result<Unit> = call { api.adminApi().setAdmin(id, SetAdminRequest(isAdmin)) }

    private suspend fun <T : Any> call(request: suspend () -> HttpResponse<T>): Result<T> = withContext(ioDispatcher) {
        resultOf {
            val response = request()
            check(response.isSuccessful) { errorMessage(response) }
            response.body()
        }
    }

    private suspend fun errorMessage(response: HttpResponse<*>): String {
        val error = resultOf { ApiJson.decodeFromString(ErrorResponse.serializer(), response.errorText()) }.getOrNull()
        return apiErrorText(error?.code) ?: error?.title ?: when (response.code()) {
            HttpStatusCode.Forbidden.value -> getString(Res.string.err_forbidden)
            HttpStatusCode.NotFound.value -> getString(Res.string.err_not_found)
            else -> getString(Res.string.err_request_failed, response.code())
        }
    }
}
