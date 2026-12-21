package de.lau5er.whatsthere.data

import de.lau5er.whatsthere.data.local.ShoppingListItemDao
import de.lau5er.whatsthere.data.local.ShoppingListItemEntity
import de.lau5er.whatsthere.ui.shopping.ShoppingItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID

class ShoppingListRepository(private val dao: ShoppingListItemDao) {

    fun observeItems(): Flow<List<ShoppingItem>> =
        dao.observeActive().map { entities -> entities.map { it.toShoppingItem() } }

    suspend fun add(
        name: String,
        quantity: Int,
        barcode: String?,
        storeId: String? = null,
        id: String = UUID.randomUUID().toString()
    ) = withContext(Dispatchers.IO) {
        require(quantity > 0) { "Item quantity must be greater than zero." }
        dao.addOrMerge(
            ShoppingListItemEntity(
                id = id,
                name = name.trim(),
                quantity = quantity,
                store = null,
                price = null,
                isBought = false,
                barcode = barcode,
                updatedAt = System.currentTimeMillis(),
                isSynced = false,
                storeId = storeId,
                isGeneric = storeId == null
            )
        )
    }

    suspend fun setBought(id: String, checked: Boolean) = withContext(Dispatchers.IO) {
        dao.updateBought(id, checked, System.currentTimeMillis())
    }

    suspend fun update(
        id: String,
        name: String,
        quantity: Int,
        storeId: String?
    ) = withContext(Dispatchers.IO) {
        require(name.isNotBlank()) { "Item name must not be blank." }
        require(quantity > 0) { "Item quantity must be greater than zero." }
        val existing = dao.getById(id) ?: throw IllegalArgumentException("Shopping item not found: $id")
        dao.upsert(
            existing.copy(
                name = name.trim(),
                quantity = quantity,
                storeId = storeId,
                isGeneric = storeId == null,
                updatedAt = System.currentTimeMillis(),
                isSynced = false
            )
        )
    }

    private fun ShoppingListItemEntity.toShoppingItem() = ShoppingItem(
        id = id,
        name = name,
        quantity = quantity,
        store = store,
        price = price,
        isBought = isBought,
        barcode = barcode,
        storeId = storeId,
        isGeneric = isGeneric
    )
}
