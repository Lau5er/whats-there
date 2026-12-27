package de.lau5er.whatsthere

import de.lau5er.whatsthere.network.AuthException
import de.lau5er.whatsthere.network.AuthRepository
import de.lau5er.whatsthere.network.ApiFactory
import de.lau5er.whatsthere.network.KeyValueStore
import de.lau5er.whatsthere.network.SessionStore
import de.lau5er.whatsthere.network.isSuccessful
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Access token on every request; on 401 one refresh and one retry. Only a rejected refresh token
// signs the user out, a network error must not (offline is normal).
class ApiFactoryTest {
    private class MemoryStore : KeyValueStore {
        val values = mutableMapOf<String, String>()
        override fun get(key: String) = values[key]
        override fun putAll(values: Map<String, String?>) =
            values.forEach { (k, v) -> if (v == null) this.values.remove(k) else this.values[k] = v }
        override val changes = emptyFlow<String>()
    }

    private val session = SessionStore(MemoryStore()).apply {
        serverUrl = "https://pantry.example.com"
        saveTokens("old-access", "refresh-1")
    }
    private val seen = mutableListOf<String>() // "<path> <authorization>"

    private fun api(handle: suspend MockRequestHandleScope.(HttpRequestData) -> io.ktor.client.request.HttpResponseData) =
        ApiFactory(session, MockEngine { request ->
            seen += "${request.url.encodedPath} ${request.headers[HttpHeaders.Authorization]}"
            handle(request)
        })

    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private val me = """{"id":"00000000-0000-0000-0000-000000000001","username":"anna","isAdmin":false,"households":[]}"""
    private val tokens = """{"accessToken":"new-access","refreshToken":"refresh-2","accessTokenExpiresAt":"2026-12-25T12:00:00Z"}"""

    @Test
    fun refreshesOnceAndRetriesWithTheNewToken() = runBlocking {
        val api = api { request ->
            when {
                request.url.encodedPath == "/api/v1/auth/refresh" -> respond(tokens, HttpStatusCode.OK, json)
                request.headers[HttpHeaders.Authorization] == "Bearer new-access" -> respond(me, HttpStatusCode.OK, json)
                else -> respond("", HttpStatusCode.Unauthorized)
            }
        }
        assertTrue(api.accountApi().getMe().isSuccessful)
        assertEquals(listOf("/api/v1/me Bearer old-access", "/api/v1/auth/refresh null", "/api/v1/me Bearer new-access"), seen)
        assertEquals("new-access", session.accessToken)
        assertEquals("refresh-2", session.refreshToken)
    }

    @Test
    fun aLoginWhoseProfileCannotBeLoadedLeavesNoSession() = runBlocking {
        session.clearTokens()
        session.localDataOwner = "https://pantry.example.com|someone-else"
        for (failure in listOf<() -> Unit>({ throw IOException("offline") }, {})) {
            val auth = AuthRepository(session, api { request ->
                if (request.url.encodedPath == "/api/v1/auth/login") respond(tokens, HttpStatusCode.OK, json)
                else { failure(); respond("", HttpStatusCode.InternalServerError) }
            })
            assertTrue(auth.login("anna", "password123").isFailure)
            assertNull(session.accessToken)
            assertEquals("https://pantry.example.com|someone-else", session.localDataOwner)
        }
    }

    @Test
    fun signingInAgainAfterAPasswordChangeSurvivesALostConnection() = runBlocking {
        session.userId = "00000000-0000-0000-0000-000000000001"
        val auth = AuthRepository(session, api { request ->
            if (request.url.encodedPath == "/api/v1/auth/login") respond(tokens, HttpStatusCode.OK, json) else throw IOException("offline")
        })
        assertTrue(auth.login("anna", "new-password123").isFailure)
        assertEquals("new-access", session.accessToken)
    }

    @Test
    fun rejectedRefreshTokenSignsOut() = runBlocking {
        val api = api { respond("", HttpStatusCode.Unauthorized) }
        assertFalse(api.accountApi().getMe().isSuccessful)
        assertNull(session.accessToken)
        assertNull(session.refreshToken)
    }

    @Test
    fun anotherTabsRefreshKeepsTheSession() = runBlocking {
        val api = api { request ->
            when {
                // The other tab won the race: the server already rotated refresh-1, and its new pair is saved.
                request.url.encodedPath == "/api/v1/auth/refresh" -> {
                    session.saveTokens("tab-access", "refresh-2")
                    respond("", HttpStatusCode.Unauthorized)
                }
                request.headers[HttpHeaders.Authorization] == "Bearer tab-access" -> respond(me, HttpStatusCode.OK, json)
                else -> respond("", HttpStatusCode.Unauthorized)
            }
        }
        assertTrue(api.accountApi().getMe().isSuccessful)
        assertEquals("tab-access", session.accessToken)
        assertEquals("refresh-2", session.refreshToken)
    }

    @Test
    fun networkErrorDuringRefreshKeepsTheSession() = runBlocking {
        val api = api { request ->
            if (request.url.encodedPath == "/api/v1/auth/refresh") throw IOException("offline")
            respond("", HttpStatusCode.Unauthorized)
        }
        val result = runCatching { api.accountApi().getMe() }
        assertTrue(result.exceptionOrNull() is IOException)
        assertEquals("old-access", session.accessToken)
    }

    @Test
    fun serverDownDuringRefreshKeepsTheSession() = runBlocking {
        val api = api { request ->
            if (request.url.encodedPath == "/api/v1/auth/refresh") respond("<html>Bad gateway</html>", HttpStatusCode.BadGateway)
            else respond("", HttpStatusCode.Unauthorized)
        }
        val result = runCatching { api.accountApi().getMe() }
        assertTrue(result.exceptionOrNull() is IOException)
        assertEquals("old-access", session.accessToken)
        assertEquals("refresh-1", session.refreshToken)
    }

    @Test
    fun aLockedLoginSaysWhenToTryAgain() = runBlocking {
        val api = api { respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "900")) }
        val error = AuthRepository(session, api).login("anna", "secret-password").exceptionOrNull() as AuthException
        assertEquals(AuthException.Reason.TOO_MANY_ATTEMPTS, error.reason)
        assertEquals(900L, error.retryAfterSeconds)
    }

    @Test
    fun registrationProblemsComeFromTheServersErrorCode() = runBlocking {
        val api = api { respond("""{"code":"password_invalid","title":"Password must be 8-128 characters","status":400}""", HttpStatusCode.BadRequest, json) }
        val error = AuthRepository(session, api).register("anna", "short", "CODE").exceptionOrNull() as AuthException
        assertEquals(AuthException.Reason.PASSWORD_INVALID, error.reason)
    }
}
