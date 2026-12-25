package de.lau5er.whatsthere.data

import de.lau5er.whatsthere.data.local.AppDatabase
import de.lau5er.whatsthere.data.local.ShoppingListItemEntity
import de.lau5er.whatsthere.data.sync.Outbox
import de.lau5er.whatsthere.network.model.PantryItemOp
import de.lau5er.whatsthere.network.model.ShoppingItemOp
import de.lau5er.whatsthere.ui.shopping.ShoppingItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID

internal fun String.uuid(): UUID = UUID.fromString(this)
internal fun newOpId(): UUID = UUID.randomUUID()

class ShoppingListRepository(private val db: AppDatabase, private val outbox: Outbox) {
    private val dao = db.shoppingListItemDao()

    fun observeItems(listId: String): Flow<List<ShoppingItem>> =
        dao.observeActive(listId).map { entities -> entities.map { it.toShoppingItem() } }

    // Adding an item that is already on the list (same name/barcode and store) raises its quantity instead.
    suspend fun add(
        listId: String, name: String, quantity: Int, barcode: String?, storeId: String? = null,
        note: String? = null, category: String? = null
    ) =
        withContext(Dispatchers.IO) {
            require(name.isNotBlank()) { "Item name must not be blank." }
            require(quantity > 0) { "Item quantity must be greater than zero." }
            val existing = dao.findMatchingActive(listId, name.trim(), barcode, storeId)
            outbox.submit(
                if (existing != null) ShoppingItemOp(opId = newOpId(), id = existing.id.uuid(), quantityDelta = quantity)
                else ShoppingItemOp(
                    opId = newOpId(), id = UUID.randomUUID(),
                    fields = listOf("listId", "name", "barcode", "storeId", "note", "category"),
                    listId = listId.uuid(), name = name.trim(), barcode = barcode, storeId = storeId?.uuid(),
                    note = note?.trim()?.ifEmpty { null }, category = category,
                    quantityDelta = quantity
                )
            )
        }

    suspend fun setBought(id: String, checked: Boolean) = withContext(Dispatchers.IO) {
        outbox.submit(ShoppingItemOp(opId = newOpId(), id = id.uuid(), fields = listOf("isBought"), isBought = checked))
    }

    suspend fun update(id: String, name: String, quantity: Int, storeId: String?, note: String?, category: String?) = withContext(Dispatchers.IO) {
        require(name.isNotBlank()) { "Item name must not be blank." }
        require(quantity > 0) { "Item quantity must be greater than zero." }
        val existing = dao.getById(id) ?: throw IllegalArgumentException("Shopping item not found: $id")
        outbox.submit(
            ShoppingItemOp(
                opId = newOpId(), id = id.uuid(), fields = listOf("name", "storeId", "note", "category"),
                name = name.trim(), storeId = storeId?.uuid(), note = note?.trim()?.ifEmpty { null }, category = category,
                quantityDelta = (quantity - existing.quantity).takeIf { it != 0 }
            )
        )
    }

    // Turns an item added by name into the scanned product (its picture follows from the server's product cache).
    suspend fun linkBarcode(id: String, barcode: String, productName: String?, category: String?) = withContext(Dispatchers.IO) {
        val keepCategory = dao.getById(id)?.category != null
        val fields = listOfNotNull(
            "barcode", "name".takeIf { !productName.isNullOrBlank() }, "category".takeIf { category != null && !keepCategory }
        )
        outbox.submit(ShoppingItemOp(opId = newOpId(), id = id.uuid(), fields = fields, barcode = barcode, name = productName?.trim(), category = category))
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        outbox.submit(ShoppingItemOp(opId = newOpId(), id = id.uuid(), delete = true))
    }

    suspend fun moveToPantry(itemId: String, householdId: String) = withContext(Dispatchers.IO) {
        val item = dao.getById(itemId)?.takeIf { !it.isDeleted && it.isBought }
            ?: throw IllegalArgumentException("Tick the item off before adding it to the pantry.")
        outbox.submit(pantryOpFor(item, householdId), ShoppingItemOp(opId = newOpId(), id = itemId.uuid(), delete = true))
    }

    suspend fun moveBoughtToPantry(listId: String, householdId: String): Int = withContext(Dispatchers.IO) {
        val bought = dao.getBoughtActive(listId)
        bought.forEach { moveToPantry(it.id, householdId) }
        bought.size
    }

    private suspend fun pantryOpFor(item: ShoppingListItemEntity, householdId: String): PantryItemOp {
        val quantity = item.quantity.coerceAtLeast(1)
        // A restock item goes back to the pantry item it was created for, whatever its name became.
        val match = item.restockForPantryItemId?.let { db.pantryItemDao().getById(it) }?.takeIf { !it.isDeleted }
            ?: db.pantryItemDao().findMatchingActive(householdId, item.name, item.barcode, item.storeId)
        return if (match != null) PantryItemOp(opId = newOpId(), id = match.id.uuid(), quantityDelta = quantity)
        else PantryItemOp(
            opId = newOpId(), id = UUID.randomUUID(),
            fields = listOf("householdId", "name", "barcode", "storeId"),
            householdId = householdId.uuid(), name = item.name, barcode = item.barcode, storeId = item.storeId?.uuid(),
            quantityDelta = quantity
        )
    }

    private fun ShoppingListItemEntity.toShoppingItem() = ShoppingItem(
        id = id,
        name = name,
        quantity = quantity,
        isBought = isBought,
        barcode = barcode,
        storeId = storeId,
        isGeneric = storeId == null,
        imageUrl = imageUrl,
        note = note,
        category = category,
        createdByUserId = createdByUserId,
        isRestock = restockForPantryItemId != null
    )
}
