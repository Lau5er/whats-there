package de.lau5er.whatsthere.ui.pantry

import de.lau5er.whatsthere.ioDispatcher
import kotlin.uuid.Uuid

import de.lau5er.whatsthere.data.ShoppingListRepository
import de.lau5er.whatsthere.data.local.AppDatabase
import de.lau5er.whatsthere.data.newOpId
import de.lau5er.whatsthere.data.sync.Outbox
import de.lau5er.whatsthere.network.model.PantryItemOp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class PantryRepository(
    private val db: AppDatabase,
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
                    storeId = it.storeId,
                    groupName = it.groupName
                )
            }
        }

    // Adding something already in the pantry (same name/barcode and store) raises its quantity instead.
    suspend fun add(
        householdId: String, name: String, quantity: Int, barcode: String?, imageUrl: String?, storeId: String?,
        targetQuantity: Int? = null, location: String? = null, groupName: String? = null
    ) = withContext(ioDispatcher) {
        require(name.isNotBlank()) { "Item name must not be blank." }
        require(quantity >= 0) { "Item quantity must not be negative." }
        val existing = dao.findMatchingActive(householdId, name.trim(), barcode, storeId)
        // Things you don't always have in stock may be added with 0; adding 0 to an existing entry changes nothing.
        if (existing != null && quantity == 0) return@withContext
        if (existing != null) return@withContext outbox.submit(PantryItemOp(opId = newOpId(), id = existing.id, quantityDelta = quantity))
        val group = groupChange(activeIn(householdId), null, groupName, targetQuantity)
        outbox.submit(
            *opsForOthers(group),
            PantryItemOp(
                opId = newOpId(), id = Uuid.random().toString(),
                fields = listOf("householdId", "name", "barcode", "imageUrl", "storeId", "targetQuantity", "location", "groupName"),
                householdId = householdId, name = name.trim(), barcode = barcode, targetQuantity = group.target,
                location = location, groupName = group.name,
                imageUrl = imageUrl, storeId = storeId, quantityDelta = quantity
            )
        )
    }

    private suspend fun activeIn(householdId: String) = dao.allActive().filter { it.householdId == householdId }

    private fun opsForOthers(group: GroupChange) = group.others.map {
        PantryItemOp(
            opId = newOpId(), id = it.id, fields = listOf("groupName", "targetQuantity"),
            groupName = group.name, targetQuantity = group.target
        )
    }.toTypedArray()

    suspend fun updateQuantity(id: String, quantity: Int) = withContext(ioDispatcher) {
        val existing = dao.getById(id) ?: throw IllegalArgumentException("Pantry item not found: $id")
        val delta = quantity.coerceAtLeast(0) - existing.quantity
        if (delta != 0) outbox.submit(PantryItemOp(opId = newOpId(), id = id, quantityDelta = delta))
    }

    suspend fun updateItem(
        id: String, name: String, quantity: Int, storeId: String?, targetQuantity: Int?, location: String?, groupName: String?
    ) =
        withContext(ioDispatcher) {
            require(name.isNotBlank()) { "Item name must not be blank." }
            require(quantity >= 0) { "Item quantity must not be negative." }
            val existing = dao.getById(id) ?: throw IllegalArgumentException("Pantry item not found: $id")
            val group = groupChange(activeIn(existing.householdId), id, groupName, targetQuantity)
            outbox.submit(
                *opsForOthers(group),
                PantryItemOp(
                    opId = newOpId(), id = id, fields = listOf("name", "storeId", "targetQuantity", "location", "groupName"),
                    name = name.trim(), storeId = storeId, targetQuantity = group.target, location = location, groupName = group.name,
                    quantityDelta = (quantity - existing.quantity).takeIf { it != 0 }
                )
            )
        }

    // Turns an item added by name into the scanned product: barcode, and its name and picture when known.
    suspend fun linkBarcode(id: String, barcode: String, productName: String?, imageUrl: String?) = withContext(ioDispatcher) {
        val fields = listOfNotNull("barcode", "name".takeIf { !productName.isNullOrBlank() }, "imageUrl".takeIf { imageUrl != null })
        outbox.submit(PantryItemOp(
            opId = newOpId(),
            id = id,
            fields = fields,
            barcode = barcode,
            name = productName?.trim(),
            imageUrl = imageUrl
        ))
    }

    suspend fun renameGroup(items: List<PantryItem>, name: String) = withContext(ioDispatcher) {
        require(name.isNotBlank()) { "Group name must not be blank." }
        outbox.submit(*items.map {
            PantryItemOp(opId = newOpId(), id = it.id, fields = listOf("groupName"), groupName = name.trim())
        }.toTypedArray())
    }

    // An uploaded photo, or null to go back to the product picture (if the item has a barcode).
    suspend fun setImageUrl(id: String, imageUrl: String?) = withContext(ioDispatcher) {
        outbox.submit(PantryItemOp(opId = newOpId(), id = id, fields = listOf("imageUrl"), imageUrl = imageUrl))
    }

    suspend fun deleteItem(id: String) = withContext(ioDispatcher) {
        outbox.submit(PantryItemOp(opId = newOpId(), id = id, delete = true))
    }

    // For a group the note says what to choose from, as in the server's own items (SyncService.DescribeAsync).
    suspend fun addToShoppingList(item: PantryItem, quantity: Int, listId: String) {
        val choices = item.alternatives.map { a ->
            val store = a.storeId?.let { db.storeDao().getChainById(it) }
            if (store == null) a.name else "${a.name} (${store.name})"
        }
        val note = choices.joinToString().take(MAX_NOTE_LENGTH)
        shoppingListRepository.add(listId, item.name, quantity, item.barcode, item.storeId, note)
    }

    private companion object {
        const val MAX_NOTE_LENGTH = 200 // the server cuts longer ones
    }
}
