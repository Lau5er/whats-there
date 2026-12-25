package de.lau5er.whatsthere.data

import de.lau5er.whatsthere.data.local.AppDatabase
import de.lau5er.whatsthere.data.local.ShoppingListEntity
import de.lau5er.whatsthere.data.sync.Outbox
import de.lau5er.whatsthere.network.model.ShoppingListOp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.util.UUID

class ShoppingListsRepository(db: AppDatabase, private val outbox: Outbox) {
    private val dao = db.shoppingListDao()

    fun observeLists(): Flow<List<ShoppingListEntity>> = dao.observeActive()

    // householdId null = private list.
    suspend fun create(name: String, householdId: String?): String = withContext(Dispatchers.IO) {
        require(name.isNotBlank() && name.length <= 100) { "List name must be between 1 and 100 characters." }
        val id = UUID.randomUUID()
        outbox.submit(
            ShoppingListOp(
                opId = newOpId(), id = id, fields = listOf("name", "householdId"),
                name = name.trim(), householdId = householdId?.uuid()
            )
        )
        id.toString()
    }

    suspend fun rename(id: String, name: String) = withContext(Dispatchers.IO) {
        require(name.isNotBlank() && name.length <= 100) { "List name must be between 1 and 100 characters." }
        outbox.submit(ShoppingListOp(opId = newOpId(), id = id.uuid(), fields = listOf("name"), name = name.trim()))
    }

    suspend fun share(id: String, householdId: String?) = withContext(Dispatchers.IO) {
        outbox.submit(
            ShoppingListOp(opId = newOpId(), id = id.uuid(), fields = listOf("householdId"), householdId = householdId?.uuid())
        )
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        outbox.submit(ShoppingListOp(opId = newOpId(), id = id.uuid(), delete = true))
    }
}
