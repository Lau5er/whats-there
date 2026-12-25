package de.lau5er.whatsthere.data.sync

import de.lau5er.whatsthere.nowMillis

import androidx.room3.withWriteTransaction
import de.lau5er.whatsthere.data.local.AppDatabase
import de.lau5er.whatsthere.data.local.PendingOpEntity
import de.lau5er.whatsthere.network.ApiJson
import de.lau5er.whatsthere.network.model.PantryItemOp
import de.lau5er.whatsthere.network.model.ShoppingItemOp
import de.lau5er.whatsthere.network.model.ShoppingListOp
import de.lau5er.whatsthere.network.model.StoreChainOp
import de.lau5er.whatsthere.network.model.StoreLocationOp

// Every local change goes through here: applied to Room right away and queued for the next sync.
class Outbox(private val db: AppDatabase, private val userId: () -> String?) {
    private val json = ApiJson

    suspend fun submit(vararg ops: Any) = db.withWriteTransaction {
        ops.forEach { op ->
            applyLocal(op)
            db.syncDao().enqueue(
                when (op) {
                    is StoreChainOp -> PendingOpEntity(
                        opId = op.opId,
                        type = STORE_CHAIN,
                        entityId = op.id,
                        json = json.encodeToString(StoreChainOp.serializer(), op)
                    )
                    is StoreLocationOp -> PendingOpEntity(
                        opId = op.opId,
                        type = STORE_LOCATION,
                        entityId = op.id,
                        json = json.encodeToString(StoreLocationOp.serializer(), op)
                    )
                    is ShoppingListOp -> PendingOpEntity(
                        opId = op.opId,
                        type = SHOPPING_LIST,
                        entityId = op.id,
                        json = json.encodeToString(ShoppingListOp.serializer(), op)
                    )
                    is ShoppingItemOp -> PendingOpEntity(
                        opId = op.opId,
                        type = SHOPPING_ITEM,
                        entityId = op.id,
                        json = json.encodeToString(ShoppingItemOp.serializer(), op)
                    )
                    is PantryItemOp -> PendingOpEntity(
                        opId = op.opId,
                        type = PANTRY_ITEM,
                        entityId = op.id,
                        json = json.encodeToString(PantryItemOp.serializer(), op)
                    )
                    else -> error("Unknown op type ${op::class}")
                }
            )
        }
    }

    fun decode(row: PendingOpEntity): Any = when (row.type) {
        STORE_CHAIN -> json.decodeFromString(StoreChainOp.serializer(), row.json)
        STORE_LOCATION -> json.decodeFromString(StoreLocationOp.serializer(), row.json)
        SHOPPING_LIST -> json.decodeFromString(ShoppingListOp.serializer(), row.json)
        SHOPPING_ITEM -> json.decodeFromString(ShoppingItemOp.serializer(), row.json)
        PANTRY_ITEM -> json.decodeFromString(PantryItemOp.serializer(), row.json)
        else -> error("Unknown op type ${row.type}")
    }

    suspend fun exists(row: PendingOpEntity): Boolean = when (row.type) {
        STORE_CHAIN -> db.storeDao().getChainById(row.entityId) != null
        STORE_LOCATION -> db.storeDao().getLocationById(row.entityId) != null
        SHOPPING_LIST -> db.shoppingListDao().getById(row.entityId) != null
        SHOPPING_ITEM -> db.shoppingListItemDao().getById(row.entityId) != null
        PANTRY_ITEM -> db.pantryItemDao().getById(row.entityId) != null
        else -> false
    }

    suspend fun applyLocal(op: Any) {
        val now = nowMillis()
        when (op) {
            is StoreChainOp -> db.storeDao().run {
                OpRules.apply(getChainById(op.id), op)?.let { upsertChain(it) }
            }
            is StoreLocationOp -> db.storeDao().run {
                OpRules.apply(getLocationById(op.id), op)?.let { upsertLocation(it) }
            }
            is ShoppingListOp -> db.shoppingListDao().run {
                OpRules.apply(getById(op.id), op, userId())?.let { upsert(it) }
            }
            is ShoppingItemOp -> db.shoppingListItemDao().run {
                OpRules.apply(getById(op.id), op, now)?.let { upsert(it) }
            }
            is PantryItemOp -> db.pantryItemDao().run {
                OpRules.apply(getById(op.id), op, now)?.let { upsert(it) }
            }
        }
    }

    companion object {
        const val STORE_CHAIN = "storeChain"
        const val STORE_LOCATION = "storeLocation"
        const val SHOPPING_LIST = "shoppingList"
        const val SHOPPING_ITEM = "shoppingItem"
        const val PANTRY_ITEM = "pantryItem"
    }
}
