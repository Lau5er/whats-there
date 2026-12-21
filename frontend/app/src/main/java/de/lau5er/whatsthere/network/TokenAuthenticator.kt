package de.lau5er.whatsthere.network

import de.lau5er.whatsthere.network.api.AuthApi
import de.lau5er.whatsthere.network.model.RefreshRequest
import de.lau5er.whatsthere.network.model.TokenResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route

class TokenAuthenticator(
    private val sessionStore: SessionStore,
    private val refreshApi: AuthApi
) : Authenticator {

    private val lock = Any()

    override fun authenticate(route: Route?, response: Response): Request? {
        // Nur Requests, die bereits einen Authorization-Header hatten, können refreshed werden
        val failedHeader = response.request.header(AUTHORIZATION) ?: return null

        // Verhindert Endlosschleifen: maximal ein Retry pro Request
        if (priorResponseCount(response) >= 2) return null

        synchronized(lock) {
            // Prüfen, ob ein paralleler Request den Token in der Zwischenzeit schon erneuert hat
            val current = sessionStore.getAccessTokenBlocking()
            if (current != null && current != failedHeader.removePrefix(BEARER_PREFIX)) {
                return response.request.withBearer(current)
            }

            val refresh = sessionStore.getRefreshTokenBlocking() ?: run {
                sessionStore.clearTokens()
                return null
            }

            // Neuen Token synchron über das AuthApi abholen
            val tokens = refreshTokens(refresh)
            if (tokens == null) {
                sessionStore.clearTokens()
                return null
            }

            // Neue Tokens direkt abspeichern
            sessionStore.saveTokens(tokens.accessToken, tokens.refreshToken)
            return response.request.withBearer(tokens.accessToken)
        }
    }

    private fun refreshTokens(refreshToken: String): TokenResponse? =
        try {
            // Da die generierte AuthApi Coroutines (suspend) nutzt, rufen wir sie hier mit runBlocking auf
            runBlocking(Dispatchers.IO) {
                val response = refreshApi.refreshToken(RefreshRequest(refreshToken))
                if (response.isSuccessful) {
                    response.body()
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            null
        }

    private fun Request.withBearer(token: String): Request =
        newBuilder().header(AUTHORIZATION, "$BEARER_PREFIX$token").build()

    private fun priorResponseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }

    private companion object {
        const val AUTHORIZATION = "Authorization"
        const val BEARER_PREFIX = "Bearer "
    }
}