package de.lau5er.whatsthere

import de.lau5er.whatsthere.data.ShoppingListRepository
import de.lau5er.whatsthere.data.local.PantryItemDao
import de.lau5er.whatsthere.data.local.PantryItemEntity
import de.lau5er.whatsthere.data.local.ShoppingListItemDao
import de.lau5er.whatsthere.data.local.ShoppingListItemEntity
import de.lau5er.whatsthere.ui.pantry.PantryItem
import de.lau5er.whatsthere.ui.pantry.PantryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PantryRepositoryTest {

    @Test
    fun shoppingListRejectsZeroQuantity() {
        val repository = ShoppingListRepository(FakeShoppingListDao())

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                repository.add("Milk", 0, barcode = null)
            }
        }
    }

    @Test
    fun addingPantryItemToShoppingListKeepsItInPantry() = runBlocking {
        val pantryEntity = PantryItemEntity(
            id = "pantry-item",
            barcode = "1234567890123",
            customName = "Milk",
            quantity = 2,
            expiryDate = null,
            updatedAt = 1,
            storeId = "store-id",
            isGeneric = false
        )
        val pantryDao = FakePantryDao(pantryEntity)
        val shoppingDao = FakeShoppingListDao()
        val repository = PantryRepository(pantryDao, ShoppingListRepository(shoppingDao))

        repository.addToShoppingList(
            PantryItem(
                id = pantryEntity.id,
                barcode = pantryEntity.barcode,
                name = pantryEntity.customName.orEmpty(),
                quantity = pantryEntity.quantity,
                storeId = pantryEntity.storeId
            ),
            quantity = 5
        )

        assertEquals(pantryEntity, pantryDao.getById(pantryEntity.id))
        val addedShoppingItem = shoppingDao.items.singleOrNull()
        assertNotNull(addedShoppingItem)
        assertEquals("Milk", addedShoppingItem?.name)
        assertEquals(5, addedShoppingItem?.quantity)
        assertEquals(pantryEntity.id, addedShoppingItem?.id)
        assertEquals("store-id", addedShoppingItem?.storeId)
        assertFalse(addedShoppingItem?.isDeleted ?: true)
    }

    @Test
    fun addingSamePantryItemAgainAddsItsQuantityToExistingShoppingItem() = runBlocking {
        val shoppingDao = FakeShoppingListDao()
        val repository = ShoppingListRepository(shoppingDao)
        val barcode = "1234567890123"

        repository.add("Milk", quantity = 3, barcode = barcode, storeId = "store-id")
        repository.add("Milk", quantity = 4, barcode = barcode, storeId = "store-id")

        val mergedItem = shoppingDao.items.single()
        assertEquals(7, mergedItem.quantity)
        assertEquals("Milk", mergedItem.name)
        assertEquals(barcode, mergedItem.barcode)
        assertEquals("store-id", mergedItem.storeId)
    }

    @Test
    fun movingBoughtItemIntoPantryAddsQuantityToExistingPantryItem() = runBlocking {
        val existing = PantryItemEntity(
            id = "existing-pantry-item",
            barcode = "1234567890123",
            customName = "Milk",
            quantity = 2,
            expiryDate = null,
            updatedAt = 1,
            storeId = "store-id",
            isGeneric = false
        )
        val pantryDao = FakePantryDao(existing)

        pantryDao.addOrMerge(
            PantryItemEntity(
                id = "new-pantry-item",
                barcode = "1234567890123",
                customName = "Milk",
                quantity = 3,
                expiryDate = null,
                updatedAt = 2,
                storeId = "store-id",
                isGeneric = false
            )
        )

        assertEquals(1, pantryDao.activeItems().size)
        assertEquals(5, pantryDao.getById("existing-pantry-item")?.quantity)
        assertEquals(1, pantryDao.getDirty().size)
        assertEquals("existing-pantry-item", pantryDao.getDirty().single().id)
    }

    @Test
    fun movingItemWithNewStoreAssignmentMergesAndUpdatesExistingGenericPantryItem() = runBlocking {
        val existing = PantryItemEntity(
            id = "shared-item-id",
            barcode = "1234567890123",
            customName = "Milk",
            quantity = 2,
            expiryDate = null,
            updatedAt = 1,
            storeId = null,
            isGeneric = true
        )
        val pantryDao = FakePantryDao(existing)

        pantryDao.addOrMerge(
            PantryItemEntity(
                id = "shared-item-id",
                barcode = "1234567890123",
                customName = "Milk",
                quantity = 3,
                expiryDate = null,
                updatedAt = 2,
                storeId = "assigned-store",
                isGeneric = false
            )
        )

        val merged = pantryDao.getById("shared-item-id")
        assertEquals(1, pantryDao.activeItems().size)
        assertEquals(5, merged?.quantity)
        assertEquals("assigned-store", merged?.storeId)
        assertEquals(false, merged?.isGeneric)
    }

    @Test
    fun acknowledgingPantryTombstoneMarksOnlyMatchingVersionAndPurgesAfterAck() = runBlocking {
        val deleted = PantryItemEntity(
            id = "deleted-item",
            barcode = null,
            customName = "",
            quantity = 0,
            expiryDate = null,
            updatedAt = 10,
            isDeleted = true,
            isSynced = false
        )
        val editedDuringSync = PantryItemEntity(
            id = "edited-item",
            barcode = null,
            customName = "Milk",
            quantity = 2,
            expiryDate = null,
            updatedAt = 20,
            isDeleted = false,
            isSynced = false
        )
        val pantryDao = FakePantryDao(deleted).also { it.upsert(editedDuringSync) }

        pantryDao.markSynced(deleted.id, deleted.updatedAt)
        pantryDao.markSynced(editedDuringSync.id, editedDuringSync.updatedAt - 1)
        pantryDao.purgeSyncedTombstones()

        assertEquals(null, pantryDao.getById(deleted.id))
        assertEquals(false, pantryDao.getById(editedDuringSync.id)?.isSynced)
        assertEquals("Milk", pantryDao.getById(editedDuringSync.id)?.customName)
    }

    private class FakePantryDao(initial: PantryItemEntity) : PantryItemDao {
        private val items = mutableMapOf(initial.id to initial)

        fun activeItems(): List<PantryItemEntity> = items.values.filterNot { it.isDeleted }

        override fun observeActive(): Flow<List<PantryItemEntity>> =
            flowOf(activeItems())

        override suspend fun upsert(item: PantryItemEntity) {
            items[item.id] = item
        }

        override suspend fun findMatchingActive(
            name: String,
            barcode: String?,
            storeId: String?
        ): PantryItemEntity? = activeItems().firstOrNull { existing ->
            (existing.storeId == storeId || existing.storeId == null) &&
                ((barcode != null && existing.barcode == barcode) ||
                    ((barcode == null || existing.barcode == null) &&
                        existing.customName.equals(name, ignoreCase = true)))
        }

        override suspend fun addOrMerge(item: PantryItemEntity) {
            val existing = getById(item.id)?.takeIf { !it.isDeleted }
                ?: findMatchingActive(item.customName.orEmpty(), item.barcode, item.storeId)
            if (existing == null) {
                upsert(item)
            } else {
                upsert(
                    existing.copy(
                        quantity = existing.quantity + item.quantity,
                        storeId = item.storeId ?: existing.storeId,
                        isGeneric = if (item.storeId != null) false else existing.isGeneric,
                        updatedAt = item.updatedAt,
                        isSynced = false
                    )
                )
            }
        }

        override suspend fun getDirty(): List<PantryItemEntity> =
            items.values.filterNot { it.isSynced }

        override suspend fun getById(id: String): PantryItemEntity? = items[id]

        override suspend fun markSynced(id: String, updatedAt: Long) {
            items[id]?.takeIf { it.updatedAt == updatedAt }?.let {
                items[id] = it.copy(isSynced = true)
            }
        }

        override suspend fun purgeSyncedTombstones() {
            items.entries.removeAll { (_, item) -> item.isDeleted && item.isSynced }
        }
    }

    private class FakeShoppingListDao : ShoppingListItemDao {
        val items = mutableListOf<ShoppingListItemEntity>()

        override fun observeActive(): Flow<List<ShoppingListItemEntity>> =
            flowOf(items.filterNot { it.isDeleted })

        override fun observeActiveForStore(storeId: String?): Flow<List<ShoppingListItemEntity>> =
            flowOf(items.filterNot { it.isDeleted })

        override suspend fun upsert(item: ShoppingListItemEntity) {
            items.removeAll { it.id == item.id }
            items.add(item)
        }

        override suspend fun addOrMerge(item: ShoppingListItemEntity) {
            val existing = getById(item.id)?.takeIf { !it.isDeleted && !it.isBought }
                ?: findMatchingActive(item.name, item.barcode, item.storeId)
            if (existing == null) {
                upsert(item)
            } else {
                upsert(
                    existing.copy(
                        quantity = existing.quantity + item.quantity,
                        updatedAt = item.updatedAt,
                        isSynced = false
                    )
                )
            }
        }

        override suspend fun findMatchingActive(
            name: String,
            barcode: String?,
            storeId: String?
        ): ShoppingListItemEntity? = items.firstOrNull { existing ->
            !existing.isDeleted && !existing.isBought &&
                existing.storeId == storeId &&
                ((barcode != null && existing.barcode == barcode) ||
                    ((barcode == null || existing.barcode == null) &&
                        existing.name.equals(name, ignoreCase = true)))
        }

        override suspend fun updateBought(id: String, isBought: Boolean, updatedAt: Long) {
            val index = items.indexOfFirst { it.id == id }
            if (index >= 0) items[index] = items[index].copy(isBought = isBought, updatedAt = updatedAt)
        }

        override suspend fun getDirty(): List<ShoppingListItemEntity> =
            items.filterNot { it.isSynced }

        override suspend fun getBoughtActive(): List<ShoppingListItemEntity> =
            items.filter { it.isBought && !it.isDeleted }

        override suspend fun getById(id: String): ShoppingListItemEntity? =
            items.firstOrNull { it.id == id }

        override suspend fun markSynced(id: String, updatedAt: Long) {
            val index = items.indexOfFirst { it.id == id && it.updatedAt == updatedAt }
            if (index >= 0) items[index] = items[index].copy(isSynced = true)
        }

        override suspend fun purgeSyncedTombstones() {
            items.removeAll { it.isDeleted && it.isSynced }
        }
    }
}
