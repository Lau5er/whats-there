package de.lau5er.whatsthere.ui.pantry

import de.lau5er.whatsthere.data.ShoppingListRepository
import de.lau5er.whatsthere.data.local.AppDatabase
import de.lau5er.whatsthere.data.newOpId
import de.lau5er.whatsthere.data.sync.Outbox
import de.lau5er.whatsthere.data.uuid
import de.lau5er.whatsthere.network.model.PantryItemOp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class PantryRepository(
    db: AppDatabase,
    private val outbox: Outbox,
    private val shoppingListRepository: ShoppingListRepository
) {
    private val dao = db.pantryItemDao()

    fun observeItems(householdId: String): Flow<List<PantryItem>> =
        dao.observeActive(householdId).map { entities ->
            entities.map {
                PantryItem(
                    id = it.id,
                    barcode = it.barcode,
                    name = it.customName,
                    quantity = it.quantity,
                    expiryDate = it.expiryDate,
                    imageUrl = it.imageUrl,
                    storeId = it.storeId
                )
            }
        }

    // Adding something already in the pantry (same name/barcode and store) raises its quantity instead.
    suspend fun add(
        householdId: String, name: String, quantity: Int, barcode: String?, expiryDate: Long?, imageUrl: String?, storeId: String?
    ) = withContext(Dispatchers.IO) {
        require(name.isNotBlank()) { "Item name must not be blank." }
        require(quantity > 0) { "Item quantity must be greater than zero." }
        val existing = dao.findMatchingActive(householdId, name.trim(), barcode, storeId)
        outbox.submit(
            if (existing != null) PantryItemOp(opId = newOpId(), id = existing.id.uuid(), quantityDelta = quantity)
            else PantryItemOp(
                opId = newOpId(), id = UUID.randomUUID(),
                fields = listOf("householdId", "name", "barcode", "expiryDate", "imageUrl", "storeId"),
                householdId = householdId.uuid(), name = name.trim(), barcode = barcode, expiryDate = expiryDate?.toOffset(),
                imageUrl = imageUrl, storeId = storeId?.uuid(), quantityDelta = quantity
            )
        )
    }

    suspend fun updateQuantity(id: String, quantity: Int) = withContext(Dispatchers.IO) {
        val existing = dao.getById(id) ?: throw IllegalArgumentException("Pantry item not found: $id")
        val delta = quantity.coerceAtLeast(0) - existing.quantity
        if (delta != 0) outbox.submit(PantryItemOp(opId = newOpId(), id = id.uuid(), quantityDelta = delta))
    }

    suspend fun updateItem(id: String, name: String, quantity: Int, expiryDate: Long?, storeId: String?) =
        withContext(Dispatchers.IO) {
            require(name.isNotBlank()) { "Item name must not be blank." }
            require(quantity >= 0) { "Item quantity must not be negative." }
            val existing = dao.getById(id) ?: throw IllegalArgumentException("Pantry item not found: $id")
            outbox.submit(
                PantryItemOp(
                    opId = newOpId(), id = id.uuid(), fields = listOf("name", "expiryDate", "storeId"),
                    name = name.trim(), expiryDate = expiryDate?.toOffset(), storeId = storeId?.uuid(),
                    quantityDelta = (quantity - existing.quantity).takeIf { it != 0 }
                )
            )
        }

    suspend fun deleteItem(id: String) = withContext(Dispatchers.IO) {
        outbox.submit(PantryItemOp(opId = newOpId(), id = id.uuid(), delete = true))
    }

    suspend fun addToShoppingList(item: PantryItem, quantity: Int, listId: String) =
        shoppingListRepository.add(listId, item.name, quantity, item.barcode, item.storeId)

    private fun Long.toOffset() = Instant.ofEpochMilli(this).atOffset(ZoneOffset.UTC)
}
