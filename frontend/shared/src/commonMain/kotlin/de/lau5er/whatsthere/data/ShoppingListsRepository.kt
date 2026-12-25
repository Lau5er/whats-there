package de.lau5er.whatsthere.data

import de.lau5er.whatsthere.ioDispatcher
import kotlin.uuid.Uuid

import de.lau5er.whatsthere.data.local.AppDatabase
import de.lau5er.whatsthere.data.local.ShoppingListEntity
import de.lau5er.whatsthere.data.sync.Outbox
import de.lau5er.whatsthere.network.model.ShoppingListOp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class ShoppingListsRepository(db: AppDatabase, private val outbox: Outbox) {
    private val dao = db.shoppingListDao()

    fun observeLists(): Flow<List<ShoppingListEntity>> = dao.observeActive()

    // householdId null = private list.
    suspend fun create(name: String, householdId: String?): String = withContext(ioDispatcher) {
        require(name.isNotBlank() && name.length <= MAX_NAME_LENGTH) { "List name must be between 1 and $MAX_NAME_LENGTH characters." }
        val id = Uuid.random().toString()
        outbox.submit(
            ShoppingListOp(
                opId = newOpId(), id = id, fields = listOf("name", "householdId"),
                name = name.trim(), householdId = householdId
            )
        )
        id
    }

    suspend fun rename(id: String, name: String) = withContext(ioDispatcher) {
        require(name.isNotBlank() && name.length <= MAX_NAME_LENGTH) { "List name must be between 1 and $MAX_NAME_LENGTH characters." }
        outbox.submit(ShoppingListOp(opId = newOpId(), id = id, fields = listOf("name"), name = name.trim()))
    }

    suspend fun share(id: String, householdId: String?) = withContext(ioDispatcher) {
        outbox.submit(
            ShoppingListOp(opId = newOpId(), id = id, fields = listOf("householdId"), householdId = householdId)
        )
    }

    suspend fun delete(id: String) = withContext(ioDispatcher) {
        outbox.submit(ShoppingListOp(opId = newOpId(), id = id, delete = true))
    }
}

private const val MAX_NAME_LENGTH = 100 // as on the server
