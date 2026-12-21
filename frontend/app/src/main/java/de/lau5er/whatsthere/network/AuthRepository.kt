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

    suspend fun login(username: String, password: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val response = apiFactory.authApi().login(LoginRequest(username, password))

                // Prüft auf HTTP 200 und extrahiert die Tokens sicher
                if (response.isSuccessful && response.body() != null) {
                    val tokens = response.body()!!
                    sessionStore.saveTokens(tokens.accessToken, tokens.refreshToken)
                } else {
                    throw IllegalStateException("Login fehlgeschlagen: HTTP ${response.code()}")
                }
            }
        }

    suspend fun register(username: String, password: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val response = apiFactory.authApi().register(RegisterRequest(username, password))

                if (response.isSuccessful && response.body() != null) {
                    val tokens = response.body()!!
                    sessionStore.saveTokens(tokens.accessToken, tokens.refreshToken)
                } else {
                    throw IllegalStateException("Registrierung fehlgeschlagen: HTTP ${response.code()}")
                }
            }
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