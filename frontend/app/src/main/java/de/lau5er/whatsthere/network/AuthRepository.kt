package de.lau5er.whatsthere.network

import android.util.Log
import de.lau5er.whatsthere.network.model.LoginRequest
import de.lau5er.whatsthere.network.model.LogoutRequest
import de.lau5er.whatsthere.network.model.RegisterRequest
import kotlinx.coroutines.Dispatchers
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

    suspend fun checkServer(): Result<Unit> = withContext(Dispatchers.IO) {
        val error: Exception = try {
            // Heißt durch die operationId in der OpenAPI 'getHealth()'
            val response = apiFactory.healthApi().getHealth()
            if (response.isSuccessful) {
                return@withContext Result.success(Unit)
            }
            IllegalStateException("HTTP ${response.code()}")
        } catch (e: Exception) {
            e
        }
        Log.e("AuthRepository", "Health check failed for ${sessionStore.getServerUrl()}", error)
        Result.failure(error)
    }

    // True on a fresh server: the first registration needs no invite code and becomes admin.
    suspend fun isSetupRequired(): Boolean = withContext(Dispatchers.IO) {
        runCatching { apiFactory.healthApi().getHealth().body()?.setupRequired == true }.getOrDefault(false)
    }

    suspend fun login(username: String, password: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val response = apiFactory.authApi().login(LoginRequest(username, password))
                val tokens = response.body()
                if (!response.isSuccessful || tokens == null) throw AuthException(
                    when (response.code()) {
                        401 -> AuthException.Reason.WRONG_CREDENTIALS
                        429 -> AuthException.Reason.TOO_MANY_ATTEMPTS
                        else -> AuthException.Reason.SERVER
                    }
                )
                sessionStore.saveTokens(tokens.accessToken, tokens.refreshToken)
                refreshProfile()
                adoptLocalData()
            }
        }

    // Registration needs an invite code, except for the very first user of a fresh server.
    // householdName/listName only matter for the first user of a fresh server (household + first list).
    suspend fun register(
        username: String, password: String, inviteCode: String, householdName: String? = null, listName: String? = null
    ): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val response = apiFactory.authApi().register(RegisterRequest(username, password, inviteCode.trim().ifEmpty { null }, householdName?.trim()?.ifEmpty { null }, listName))
                val tokens = response.body()
                if (!response.isSuccessful || tokens == null) throw AuthException(
                    when (response.code()) {
                        409 -> AuthException.Reason.USERNAME_TAKEN
                        429 -> AuthException.Reason.TOO_MANY_ATTEMPTS
                        400 -> registrationProblem(response.errorBody()?.string().orEmpty())
                        else -> AuthException.Reason.SERVER
                    }
                )
                sessionStore.saveTokens(tokens.accessToken, tokens.refreshToken)
                refreshProfile()
                adoptLocalData()
            }
        }

    // The server answers 400 with field errors (validation) or a title (business rule).
    private fun registrationProblem(body: String): AuthException.Reason = when {
        "\"Username\"" in body || "Username must" in body -> AuthException.Reason.USERNAME_INVALID
        "\"Password\"" in body || "Password must" in body -> AuthException.Reason.PASSWORD_INVALID
        else -> AuthException.Reason.INVITE_INVALID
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
    suspend fun refreshProfile() = withContext(Dispatchers.IO) {
        val me = apiFactory.accountApi().getMe().body() ?: return@withContext
        sessionStore.userId = me.id.toString()
        sessionStore.username = me.username
        sessionStore.isAdmin = me.isAdmin
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        val refresh = sessionStore.getRefreshToken()
        if (refresh != null) {
            try {
                apiFactory.authApi().logout(LogoutRequest(refresh))
            } catch (e: Exception) {
                // Fehler beim Server ignorieren: Lokal wird die Session in jedem Fall gelöscht
                Log.w("AuthRepository", "Logout auf dem Server fehlgeschlagen", e)
            }
        }
        sessionStore.clearTokens()
    }
}

class AuthException(val reason: Reason) : Exception(reason.name) {
    enum class Reason { WRONG_CREDENTIALS, USERNAME_INVALID, PASSWORD_INVALID, USERNAME_TAKEN, INVITE_INVALID, TOO_MANY_ATTEMPTS, SERVER }
}
