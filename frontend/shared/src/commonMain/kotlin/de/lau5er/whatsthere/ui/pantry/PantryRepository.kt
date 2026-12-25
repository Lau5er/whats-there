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
                    targetQuantity = it.targetQuantity,
                    location = it.location,
                    imageUrl = it.imageUrl,
                    storeId = it.storeId
                )
            }
        }

    // Adding something already in the pantry (same name/barcode and store) raises its quantity instead.
    suspend fun add(
        householdId: String, name: String, quantity: Int, barcode: String?, imageUrl: String?, storeId: String?,
        targetQuantity: Int? = null, location: String? = null
    ) = withContext(Dispatchers.IO) {
        require(name.isNotBlank()) { "Item name must not be blank." }
        require(quantity >= 0) { "Item quantity must not be negative." }
        val existing = dao.findMatchingActive(householdId, name.trim(), barcode, storeId)
        // Things you don't always have in stock may be added with 0; adding 0 to an existing entry changes nothing.
        if (existing != null && quantity == 0) return@withContext
        outbox.submit(
            if (existing != null) PantryItemOp(opId = newOpId(), id = existing.id.uuid(), quantityDelta = quantity)
            else PantryItemOp(
                opId = newOpId(), id = UUID.randomUUID(),
                fields = listOf("householdId", "name", "barcode", "imageUrl", "storeId", "targetQuantity", "location"),
                householdId = householdId.uuid(), name = name.trim(), barcode = barcode, targetQuantity = targetQuantity,
                location = location,
                imageUrl = imageUrl, storeId = storeId?.uuid(), quantityDelta = quantity
            )
        )
    }

    suspend fun updateQuantity(id: String, quantity: Int) = withContext(Dispatchers.IO) {
        val existing = dao.getById(id) ?: throw IllegalArgumentException("Pantry item not found: $id")
        val delta = quantity.coerceAtLeast(0) - existing.quantity
        if (delta != 0) outbox.submit(PantryItemOp(opId = newOpId(), id = id.uuid(), quantityDelta = delta))
    }

    suspend fun updateItem(id: String, name: String, quantity: Int, storeId: String?, targetQuantity: Int?, location: String?) =
        withContext(Dispatchers.IO) {
            require(name.isNotBlank()) { "Item name must not be blank." }
            require(quantity >= 0) { "Item quantity must not be negative." }
            val existing = dao.getById(id) ?: throw IllegalArgumentException("Pantry item not found: $id")
            outbox.submit(
                PantryItemOp(
                    opId = newOpId(), id = id.uuid(), fields = listOf("name", "storeId", "targetQuantity", "location"),
                    name = name.trim(), storeId = storeId?.uuid(), targetQuantity = targetQuantity, location = location,
                    quantityDelta = (quantity - existing.quantity).takeIf { it != 0 }
                )
            )
        }

    // Turns an item added by name into the scanned product: barcode, and its name and picture when known.
    suspend fun linkBarcode(id: String, barcode: String, productName: String?, imageUrl: String?) = withContext(Dispatchers.IO) {
        val fields = listOfNotNull("barcode", "name".takeIf { !productName.isNullOrBlank() }, "imageUrl".takeIf { imageUrl != null })
        outbox.submit(PantryItemOp(opId = newOpId(), id = id.uuid(), fields = fields, barcode = barcode, name = productName?.trim(), imageUrl = imageUrl))
    }

    suspend fun deleteItem(id: String) = withContext(Dispatchers.IO) {
        outbox.submit(PantryItemOp(opId = newOpId(), id = id.uuid(), delete = true))
    }

    suspend fun addToShoppingList(item: PantryItem, quantity: Int, listId: String) =
        shoppingListRepository.add(listId, item.name, quantity, item.barcode, item.storeId)
}
