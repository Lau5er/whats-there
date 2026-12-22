package de.lau5er.whatsthere.network

import android.util.Log
import de.lau5er.whatsthere.network.model.LoginRequest
import de.lau5er.whatsthere.network.model.LogoutRequest
import de.lau5er.whatsthere.network.model.RegisterRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AuthRepository(
    private val sessionStore: SessionStore,
    private val apiFactory: ApiFactory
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
                check(response.isSuccessful && tokens != null) {
                    if (response.code() == 401) "Wrong username or password" else "Login failed: HTTP ${response.code()}"
                }
                sessionStore.saveTokens(tokens.accessToken, tokens.refreshToken)
                refreshProfile()
            }
        }

    // Registration needs an invite code from a household member or admin; there is no open sign-up.
    suspend fun register(username: String, password: String, inviteCode: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val response = apiFactory.authApi().register(RegisterRequest(username, password, inviteCode.trim().ifEmpty { null }))
                val tokens = response.body()
                check(response.isSuccessful && tokens != null) {
                    when (response.code()) {
                        409 -> "Username is already taken"
                        400 -> "Invalid input or invite code"
                        else -> "Registration failed: HTTP ${response.code()}"
                    }
                }
                sessionStore.saveTokens(tokens.accessToken, tokens.refreshToken)
                refreshProfile()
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