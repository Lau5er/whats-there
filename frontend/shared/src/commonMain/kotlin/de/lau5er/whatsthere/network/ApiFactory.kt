package de.lau5er.whatsthere.network

import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.jsonObject
import io.ktor.http.isSuccess
import io.ktor.http.contentType
import io.ktor.http.ContentType
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.client.request.setBody
import io.ktor.client.request.get
import io.ktor.client.request.post
import de.lau5er.whatsthere.network.api.AccountApi
import de.lau5er.whatsthere.network.api.AdminApi
import de.lau5er.whatsthere.network.api.AuthApi
import de.lau5er.whatsthere.network.api.GeocodingApi
import de.lau5er.whatsthere.network.api.HealthApi
import de.lau5er.whatsthere.network.api.HouseholdsApi
import de.lau5er.whatsthere.network.api.ProductsApi
import de.lau5er.whatsthere.network.api.SyncApi
import de.lau5er.whatsthere.network.model.RefreshRequest
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.plugin
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.sync.Mutex
import kotlinx.io.IOException
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

// Same settings the generated client always used; the outbox stores ops with it, so keep them stable.
val ApiJson = Json {
    encodeDefaults = true
    ignoreUnknownKeys = true
    isLenient = true
}

// engine: only for tests (Ktor MockEngine); the platform default otherwise.
class ApiFactory(private val sessionStore: SessionStore, private val engine: HttpClientEngine? = null) {

    // Unauthenticated client (login, register, health, token refresh).
    private val baseClient = newClient()

    private val refreshMutex = Mutex()

    // Sends the access token and, on 401, refreshes it once and retries. Also used for map tiles and images.
    val authenticatedClient: HttpClient = newClient().also { client ->
        client.plugin(HttpSend).intercept { request ->
            val sent = sessionStore.accessToken
            if (sent != null) request.headers[HttpHeaders.Authorization] = "Bearer $sent"
            val call = execute(request)
            if (sent == null || call.response.status != HttpStatusCode.Unauthorized) return@intercept call
            val fresh = refreshMutex.withLock {
                // Another request may have refreshed the token meanwhile.
                sessionStore.accessToken?.takeIf { it != sent } ?: refreshTokens()
            } ?: return@intercept call
            request.headers[HttpHeaders.Authorization] = "Bearer $fresh"
            execute(request)
        }
    }

    private suspend fun refreshTokens(): String? {
        val refresh = sessionStore.refreshToken ?: return signedOut()
        // Network errors propagate; only a rejected refresh token signs the user out. A server that is down
        // or restarting (502/503 from a proxy such as Cloudflare) is no reason to drop the session.
        val response = authApi().refreshToken(RefreshRequest(refresh))
        if (!response.isSuccessful && response.code() != HttpStatusCode.Unauthorized.value) {
            throw IOException("Token refresh failed: HTTP ${response.code()}")
        }
        val tokens = response.bodyOrNull() ?: return afterRejected(refresh)
        sessionStore.saveTokens(tokens.accessToken, tokens.refreshToken)
        return tokens.accessToken
    }

    // Rejected because another browser tab (same stored tokens) used it a moment earlier: take its new pair.
    private suspend fun afterRejected(refresh: String): String? =
        sessionStore.tokensReplacing(refresh)
            ?: run { delay(OTHER_TAB_WAIT); sessionStore.tokensReplacing(refresh) }
            ?: signedOut()

    private fun signedOut(): String? {
        sessionStore.clearTokens()
        return null
    }

    // The access token saved by someone else after `refresh` was replaced, or null if nothing changed.
    private fun SessionStore.tokensReplacing(refresh: String) = accessToken?.takeIf { refreshToken != refresh }

    private val baseUrl get() = sessionStore.serverUrl.trimEnd('/')

    fun authApi() = AuthApi(baseUrl, baseClient)
    fun healthApi() = HealthApi(baseUrl, baseClient)
    fun syncApi() = SyncApi(baseUrl, authenticatedClient)

    // Item photos are plain image bodies, outside the generated API (see PhotosController on the server).
    suspend fun uploadPhoto(householdId: String, jpeg: ByteArray): String {
        val response = authenticatedClient.post("$baseUrl/api/v1/households/$householdId/photos") {
            contentType(ContentType.Image.JPEG)
            setBody(jpeg)
        }
        check(response.status == HttpStatusCode.Created) { "Photo upload failed: HTTP ${response.status.value}" }
        return Json.parseToJsonElement(response.bodyAsText()).jsonObject.getValue("url").jsonPrimitive.content
    }

    suspend fun photoBytes(path: String): ByteArray {
        val response = authenticatedClient.get(baseUrl + path)
        if (!response.status.isSuccess()) throw IOException("Photo failed: HTTP ${response.status.value}")
        return response.bodyAsBytes()
    }
    fun productApi() = ProductsApi(baseUrl, authenticatedClient)
    fun geocodingApi() = GeocodingApi(baseUrl, authenticatedClient)
    fun accountApi() = AccountApi(baseUrl, authenticatedClient)
    fun householdsApi() = HouseholdsApi(baseUrl, authenticatedClient)
    fun adminApi() = AdminApi(baseUrl, authenticatedClient)

    private fun newClient(): HttpClient {
        val config: HttpClientConfig<*>.() -> Unit = { install(ContentNegotiation) { json(ApiJson) } }
        return (engine?.let { HttpClient(it, config) } ?: HttpClient(config)).also { client ->
            // The browser engine reports a failed fetch (offline) as an Error; callers handle IOExceptions.
            client.plugin(HttpSend).intercept { request ->
                try {
                    execute(request)
                } catch (@Suppress("TooGenericExceptionCaught") e: Error) {
                    throw IOException(e.message ?: "Network error", e)
                }
            }
        }
    }
}

// Long enough for another tab's refresh response to arrive and be saved.
private val OTHER_TAB_WAIT = 2.seconds
