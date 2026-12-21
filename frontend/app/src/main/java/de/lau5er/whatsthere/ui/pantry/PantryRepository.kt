package de.lau5er.whatsthere.ui.pantry

import de.lau5er.whatsthere.data.ShoppingListRepository
import de.lau5er.whatsthere.data.local.PantryItemDao
import de.lau5er.whatsthere.data.local.PantryItemEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class PantryRepository(
    private val dao: PantryItemDao,
    private val shoppingListRepository: ShoppingListRepository
) : PantryRepositoryInterface {

    override fun observeItems(): Flow<List<PantryItem>> =
        dao.observeActive().map { entities ->
            entities.map { entity ->
                PantryItem(
                    id = entity.id,
                    barcode = entity.barcode,
                    name = entity.customName ?: "",
                    quantity = entity.quantity,
                    expiryDate = entity.expiryDate,
                    brand = entity.brand,
                    imageUrl = entity.imageUrl,
                    storeId = entity.storeId
                )
            }
        }

    override suspend fun add(name: String, quantity: Int, barcode: String?, expiryDate: Long?, brand: String?, imageUrl: String?, storeId: String?) = withContext(Dispatchers.IO) {
        dao.upsert(
            PantryItemEntity(
                id = java.util.UUID.randomUUID().toString(),
                barcode = barcode,
                customName = name,
                quantity = quantity,
                expiryDate = expiryDate,
                updatedAt = System.currentTimeMillis(),
                isSynced = false,
                brand = brand,
                imageUrl = imageUrl,
                storeId = storeId,
                isGeneric = storeId == null
            )
        )
    }

    override suspend fun updateQuantity(id: String, quantity: Int) = withContext(Dispatchers.IO) {
        val existing = dao.getById(id) ?: run {
            throw IllegalArgumentException("Pantry item not found: $id")
        }
        dao.upsert(
            PantryItemEntity(
                id = id,
                barcode = existing.barcode,
                customName = existing.customName,
                quantity = quantity,
                expiryDate = existing.expiryDate,
                updatedAt = System.currentTimeMillis(),
                isSynced = false,
                brand = existing.brand,
                imageUrl = existing.imageUrl,
                storeId = existing.storeId,
                isGeneric = existing.isGeneric
            )
        )
    }

    suspend fun updateItem(
        id: String,
        name: String,
        quantity: Int,
        expiryDate: Long?,
        storeId: String?
    ) = withContext(Dispatchers.IO) {
        require(name.isNotBlank()) { "Item name must not be blank." }
        require(quantity >= 0) { "Item quantity must not be negative." }
        val existing = dao.getById(id) ?: throw IllegalArgumentException("Pantry item not found: $id")
        dao.upsert(
            existing.copy(
                customName = name.trim(),
                quantity = quantity,
                expiryDate = expiryDate,
                storeId = storeId,
                isGeneric = storeId == null,
                updatedAt = System.currentTimeMillis(),
                isSynced = false
            )
        )
    }

    override suspend fun deleteItem(id: String) = withContext(Dispatchers.IO) {
        dao.upsert(
            PantryItemEntity(
                id = id,
                barcode = null,
                customName = "",
                quantity = 0,
                expiryDate = null,
                updatedAt = System.currentTimeMillis(),
                isDeleted = true,
                deletedAt = System.currentTimeMillis()
            )
        )
    }

    override suspend fun addToShoppingList(item: PantryItem, quantity: Int) = withContext(Dispatchers.IO) {
        require(quantity > 0) { "Shopping-list quantity must be greater than zero." }
        shoppingListRepository.add(item.name, quantity, item.barcode, item.storeId, id = item.id)
    }
}

interface PantryRepositoryInterface {
    fun observeItems(): Flow<List<PantryItem>>
    suspend fun add(
        name: String,
        quantity: Int,
        barcode: String?,
        expiryDate: Long?,
        brand: String?,
        imageUrl: String?,
        storeId: String? = null
    )
    suspend fun updateQuantity(id: String, quantity: Int)
    suspend fun deleteItem(id: String)
    suspend fun addToShoppingList(item: PantryItem, quantity: Int)
}