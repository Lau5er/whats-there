package de.lau5er.whatsthere

import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import de.lau5er.whatsthere.data.SyncRepository
import de.lau5er.whatsthere.data.local.AppDatabase
import de.lau5er.whatsthere.data.sync.Outbox
import de.lau5er.whatsthere.network.ApiFactory
import de.lau5er.whatsthere.network.ApiJson
import de.lau5er.whatsthere.network.KeyValueStore
import de.lau5er.whatsthere.network.SessionStore
import de.lau5er.whatsthere.network.model.StoreChainOp
import de.lau5er.whatsthere.network.model.SyncRequest
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.util.UUID
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

// After a long time offline the outbox goes out in parts, in order; a failure keeps what was not sent.
@RunWith(AndroidJUnit4::class)
class SyncBatchTest {
    private object MemoryStore : KeyValueStore {
        private val values = mutableMapOf<String, String>()
        override fun get(key: String) = values[key]
        override fun putAll(values: Map<String, String?>) =
            values.forEach { (k, v) -> if (v == null) this.values.remove(k) else this.values[k] = v }
        override val changes = emptyFlow<String>()
    }

    @Test
    fun aLargeOutboxIsSentInPartsAndResumesAfterAFailure() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder<AppDatabase>(InstrumentationRegistry.getInstrumentation().targetContext)
            .setDriver(AndroidSQLiteDriver()).build()
        val session = SessionStore(MemoryStore).apply {
            serverUrl = "https://pantry.example.com"
            saveTokens("access", "refresh")
        }
        val received = mutableListOf<List<String>>()
        var failAt = 1 // the second request
        val api = ApiFactory(session, MockEngine { request ->
            if (received.size == failAt) {
                failAt = -1
                return@MockEngine respond("", HttpStatusCode.BadGateway)
            }
            received += ApiJson.decodeFromString(SyncRequest.serializer(), request.body.toByteArray().decodeToString())
                .storeChainOps.orEmpty().map { it.name.orEmpty() }
            respond(
                """{"cursor":${received.size},"households":[],"shoppingListIds":[],"rejectedOpIds":[],"storeChains":[],""" +
                    """"storeLocations":[],"shoppingLists":[],"shoppingItems":[],"pantryItems":[],"checkoffEvents":[]}""",
                HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json")
            )
        })
        val names = (1..1100).map { "Store $it" }
        Outbox(db) { null }.submit(*names.map {
            StoreChainOp(opId = UUID.randomUUID().toString(), id = UUID.randomUUID().toString(), fields = listOf("name"), name = it)
        }.toTypedArray())

        val sync = SyncRepository(db, session, api)
        assertTrue(sync.sync().isFailure)
        assertEquals(600, db.syncDao().pendingOps().size)
        assertTrue(sync.sync().isSuccess)

        assertEquals(listOf(500, 500, 100), received.map { it.size })
        assertEquals(names, received.flatten())
        assertEquals(0, db.syncDao().pendingOps().size)
        db.close()
    }
}
