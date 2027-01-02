package de.lau5er.whatsthere.data

import kotlinx.coroutines.flow.combine
import de.lau5er.whatsthere.ioDispatcher
import kotlin.uuid.Uuid

import de.lau5er.whatsthere.data.local.AppDatabase
import de.lau5er.whatsthere.data.local.PantryItemEntity
import de.lau5er.whatsthere.data.local.ShoppingListItemEntity
import de.lau5er.whatsthere.data.sync.Outbox
import de.lau5er.whatsthere.network.model.PantryItemOp
import de.lau5er.whatsthere.network.model.ShoppingItemOp
import de.lau5er.whatsthere.ui.shopping.ShoppingItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

internal fun newOpId(): String = Uuid.random().toString()

class ShoppingListRepository(private val db: AppDatabase, private val outbox: Outbox) {
    private val dao = db.shoppingListItemDao()

    fun observeItems(listId: String): Flow<List<ShoppingItem>> =
        combine(dao.observeActive(listId), db.pantryItemDao().observeWithOwnPhotos()) { entities, photos ->
            entities.map { it.toShoppingItem(pantryPhotoFor(it, photos)) }
        }

    // Adding an item that is already on the list (same name/barcode and store) raises its quantity instead.
    suspend fun add(
        listId: String, name: String, quantity: Int, barcode: String?, storeId: String? = null,
        note: String? = null, category: String? = null
    ) =
        withContext(ioDispatcher) {
            require(name.isNotBlank()) { "Item name must not be blank." }
            require(quantity > 0) { "Item quantity must be greater than zero." }
            val existing = dao.findMatchingActive(listId, name.trim(), barcode, storeId)
            outbox.submit(
                if (existing != null) ShoppingItemOp(opId = newOpId(), id = existing.id, quantityDelta = quantity)
                else ShoppingItemOp(
                    opId = newOpId(), id = Uuid.random().toString(),
                    fields = listOf("listId", "name", "barcode", "storeId", "note", "category"),
                    listId = listId, name = name.trim(), barcode = barcode, storeId = storeId,
                    note = note?.trim()?.ifEmpty { null }, category = category,
                    quantityDelta = quantity
                )
            )
        }

    suspend fun setBought(id: String, checked: Boolean) = withContext(ioDispatcher) {
        outbox.submit(ShoppingItemOp(opId = newOpId(), id = id, fields = listOf("isBought"), isBought = checked))
    }

    suspend fun update(
        id: String,
        name: String,
        quantity: Int,
        storeId: String?,
        note: String?,
        category: String?
    ) = withContext(ioDispatcher) {
        require(name.isNotBlank()) { "Item name must not be blank." }
        require(quantity > 0) { "Item quantity must be greater than zero." }
        val existing = dao.getById(id) ?: throw IllegalArgumentException("Shopping item not found: $id")
        outbox.submit(
            ShoppingItemOp(
                opId = newOpId(), id = id, fields = listOf("name", "storeId", "note", "category"),
                name = name.trim(), storeId = storeId, note = note?.trim()?.ifEmpty { null }, category = category,
                quantityDelta = (quantity - existing.quantity).takeIf { it != 0 }
            )
        )
    }

    // Turns an item added by name into the scanned product (its picture follows from the server's product cache).
    suspend fun linkBarcode(id: String, barcode: String, productName: String?, category: String?) = withContext(ioDispatcher) {
        val keepCategory = dao.getById(id)?.category != null
        val fields = listOfNotNull(
            "barcode", "name".takeIf { !productName.isNullOrBlank() }, "category".takeIf { category != null && !keepCategory }
        )
        outbox.submit(ShoppingItemOp(
            opId = newOpId(),
            id = id,
            fields = fields,
            barcode = barcode,
            name = productName?.trim(),
            category = category
        ))
    }

    suspend fun delete(id: String) = withContext(ioDispatcher) {
        outbox.submit(ShoppingItemOp(opId = newOpId(), id = id, delete = true))
    }

    // The pantry items a shopping item can have been bought as, if it stands for a group of alternatives.
    suspend fun alternativesFor(itemId: String, householdId: String): List<PantryItemEntity> = withContext(ioDispatcher) {
        dao.getById(itemId)?.let { alternativesFor(it, householdId) }.orEmpty()
    }

    private suspend fun alternativesFor(item: ShoppingListItemEntity, householdId: String): List<PantryItemEntity> {
        val group = item.restockForPantryItemId?.let { db.pantryItemDao().getById(it)?.groupName } ?: item.name
        return db.pantryItemDao().allActive().filter { it.householdId == householdId && it.groupName.equals(group, ignoreCase = true) }
    }

    // [pantryItemId]: which alternative it is; otherwise the best match.
    suspend fun moveToPantry(itemId: String, householdId: String, pantryItemId: String? = null) = withContext(ioDispatcher) {
        val item = dao.getById(itemId)?.takeIf { !it.isDeleted && it.isBought }
            ?: throw IllegalArgumentException("Tick the item off before adding it to the pantry.")
        outbox.submit(pantryOpFor(item, householdId, pantryItemId), ShoppingItemOp(opId = newOpId(), id = itemId, delete = true))
    }

    suspend fun moveBoughtToPantry(listId: String, householdId: String): Int = withContext(ioDispatcher) {
        val bought = dao.getBoughtActive(listId)
        bought.forEach { moveToPantry(it.id, householdId) }
        bought.size
    }

    private suspend fun pantryOpFor(item: ShoppingListItemEntity, householdId: String, pantryItemId: String?): PantryItemOp {
        val quantity = item.quantity.coerceAtLeast(1)
        // A restock item goes back to the pantry item it was created for, whatever its name became.
        val match = (pantryItemId ?: item.restockForPantryItemId)?.let { db.pantryItemDao().getById(it) }?.takeIf { !it.isDeleted }
            ?: db.pantryItemDao().findMatchingActive(householdId, item.name, item.barcode, item.storeId)
            ?: alternativesFor(item, householdId).firstOrNull()
        return if (match != null) PantryItemOp(opId = newOpId(), id = match.id, quantityDelta = quantity)
        else PantryItemOp(
            opId = newOpId(), id = Uuid.random().toString(),
            fields = listOf("householdId", "name", "barcode", "storeId"),
            householdId = householdId, name = item.name, barcode = item.barcode, storeId = item.storeId,
            quantityDelta = quantity
        )
    }

    private fun ShoppingListItemEntity.toShoppingItem(photo: String? = null) = ShoppingItem(
        id = id,
        name = name,
        quantity = quantity,
        isBought = isBought,
        barcode = barcode,
        storeId = storeId,
        isGeneric = storeId == null,
        imageUrl = photo ?: imageUrl, // the household's own photo wins over the product picture
        note = note,
        category = category,
        createdByUserId = createdByUserId,
        isRestock = restockForPantryItemId != null
    )
}
