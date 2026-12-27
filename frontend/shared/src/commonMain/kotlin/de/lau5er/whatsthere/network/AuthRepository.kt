package de.lau5er.whatsthere.network

import de.lau5er.whatsthere.network.model.ErrorResponse
import de.lau5er.whatsthere.ioDispatcher
import de.lau5er.whatsthere.data.resultOf
import io.ktor.http.HttpStatusCode

import de.lau5er.whatsthere.network.model.LoginRequest
import de.lau5er.whatsthere.network.model.LogoutRequest
import de.lau5er.whatsthere.network.model.RegisterRequest
import kotlinx.coroutines.withContext

class AuthRepository(
    private val sessionStore: SessionStore,
    private val apiFactory: ApiFactory,
    // Wipes the local database; called when a different account or server signs in.
    private val clearLocalData: suspend () -> Unit = {}
) {

    suspend fun isLoggedIn(): Boolean = sessionStore.accessToken != null
    suspend fun isServerConfigured(): Boolean = sessionStore.isServerConfigured()
    suspend fun getServerUrl(): String = sessionStore.getServerUrl()

    suspend fun saveServerUrl(url: String) {
        sessionStore.setServerUrl(url)
    }

    suspend fun markServerConfigured() {
        sessionStore.setServerConfigured(true)
    }

    suspend fun checkServer(): Result<Unit> = withContext(ioDispatcher) {
        resultOf {
            val response = apiFactory.healthApi().getHealth()
            check(response.isSuccessful) { "HTTP ${response.code()}" }
        }.onFailure { println("Health check failed for ${sessionStore.getServerUrl()}: $it") }
    }

    // True on a fresh server: the first registration needs no invite code and becomes admin.
    suspend fun isSetupRequired(): Boolean = withContext(ioDispatcher) {
        resultOf { apiFactory.healthApi().getHealth().bodyOrNull()?.setupRequired == true }.getOrDefault(false)
    }

    suspend fun login(username: String, password: String): Result<Unit> =
        withContext(ioDispatcher) {
            resultOf {
                val response = apiFactory.authApi().login(LoginRequest(username, password, deviceKey = sessionStore.deviceKey))
                val tokens = response.bodyOrNull()
                if (!response.isSuccessful || tokens == null) throw AuthException(
                    when (response.code()) {
                        HttpStatusCode.Unauthorized.value -> AuthException.Reason.WRONG_CREDENTIALS
                        HttpStatusCode.TooManyRequests.value -> AuthException.Reason.TOO_MANY_ATTEMPTS
                        else -> AuthException.Reason.SERVER
                    },
                    retryAfterSeconds = response.retryAfterSeconds()
                )
                startSession(tokens.accessToken, tokens.refreshToken)
            }
        }

    // Registration needs an invite code, except for the very first user of a fresh server.
    // householdName/listName only matter for the first user of a fresh server (household + first list).
    suspend fun register(
        username: String, password: String, inviteCode: String, householdName: String? = null, listName: String? = null
    ): Result<Unit> =
        withContext(ioDispatcher) {
            resultOf {
                val response = apiFactory.authApi().register(RegisterRequest(
                    username,
                    password,
                    inviteCode.trim().ifEmpty { null },
                    householdName?.trim()?.ifEmpty { null },
                    listName,
                    deviceKey = sessionStore.deviceKey
                ))
                val tokens = response.bodyOrNull()
                if (!response.isSuccessful || tokens == null) throw AuthException(
                    when (response.code()) {
                        HttpStatusCode.Conflict.value -> AuthException.Reason.USERNAME_TAKEN
                        HttpStatusCode.TooManyRequests.value -> AuthException.Reason.TOO_MANY_ATTEMPTS
                        HttpStatusCode.BadRequest.value -> registrationProblem(response.errorText().orEmpty())
                        else -> AuthException.Reason.SERVER
                    },
                    retryAfterSeconds = response.retryAfterSeconds()
                )
                startSession(tokens.accessToken, tokens.refreshToken)
            }
        }

    // The server answers 400 with field errors (validation) or a title (business rule).
    // By the server's error code; older servers only sent English text.
    private fun registrationProblem(body: String): AuthException.Reason {
        val code = resultOf { ApiJson.decodeFromString(ErrorResponse.serializer(), body).code }.getOrNull()
        fun means(expected: String, field: String) =
            code == expected || code == null && ("\"$field\"" in body || "$field must" in body)
        return when {
            means("username_invalid", "Username") -> AuthException.Reason.USERNAME_INVALID
            means("password_invalid", "Password") -> AuthException.Reason.PASSWORD_INVALID
            else -> AuthException.Reason.INVITE_INVALID
        }
    }

    // All or nothing: a session without the owner check below would show and sync the previous user's data.
    // Signing in again after a password change keeps the session, it is the same user.
    private suspend fun startSession(access: String, refresh: String) {
        val sameUser = sessionStore.userId != null
        var started = false
        try {
            sessionStore.saveTokens(access, refresh)
            refreshProfile()
            if (sessionStore.userId == null) throw AuthException(AuthException.Reason.SERVER)
            adoptLocalData()
            started = true
        } finally {
            if (!started && !sameUser) sessionStore.clearTokens()
        }
    }

    // A reset server or another account must not inherit this device's data or sync cursor.
    private suspend fun adoptLocalData() {
        val owner = "${sessionStore.serverUrl}|${sessionStore.userId}"
        if (sessionStore.localDataOwner != owner) {
            clearLocalData()
            sessionStore.localDataOwner = owner
        }
    }

    // Caches who we are (id, admin flag) for offline use.
    suspend fun refreshProfile() = withContext(ioDispatcher) {
        val me = apiFactory.accountApi().getMe().bodyOrNull() ?: return@withContext
        sessionStore.userId = me.id
        sessionStore.username = me.username
        sessionStore.isAdmin = me.isAdmin
    }

    // Ends the sessions of every device on the server (this one too); the caller then logs out locally.
    suspend fun signOutEverywhere(): Result<Unit> = withContext(ioDispatcher) {
        resultOf {
            val response = apiFactory.accountApi().signOutEverywhere()
            check(response.isSuccessful) { "HTTP ${response.code()}" }
        }
    }

    suspend fun logout() = withContext(ioDispatcher) {
        val refresh = sessionStore.getRefreshToken()
        if (refresh != null) {
            // The session ends locally either way; the server forgets the token on its own later.
            resultOf { apiFactory.authApi().logout(LogoutRequest(refresh)) }
        }
        sessionStore.clearTokens()
    }
}

// [retryAfterSeconds]: with TOO_MANY_ATTEMPTS, when the server accepts the next try.
class AuthException(val reason: Reason, val retryAfterSeconds: Long? = null) : Exception(reason.name) {
    enum class Reason { WRONG_CREDENTIALS, USERNAME_INVALID, PASSWORD_INVALID, USERNAME_TAKEN, INVITE_INVALID, TOO_MANY_ATTEMPTS, SERVER }
}
