package de.lau5er.whatsthere

import de.lau5er.whatsthere.data.local.PantryItemEntity
import de.lau5er.whatsthere.data.local.ShoppingListItemEntity
import de.lau5er.whatsthere.data.sync.OpRules
import de.lau5er.whatsthere.network.model.PantryItemOp
import de.lau5er.whatsthere.network.model.ShoppingItemOp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class OpRulesTest {
    private val itemId: UUID = UUID.randomUUID()
    private val listId: UUID = UUID.randomUUID()
    private val item = ShoppingListItemEntity(id = itemId.toString(), listId = listId.toString(), name = "Milk", quantity = 2)

    @Test
    fun createNeedsRequiredFields() {
        val incomplete = ShoppingItemOp(opId = UUID.randomUUID(), id = itemId, fields = listOf("name"), name = "Milk")
        assertNull(OpRules.apply(null, incomplete, now = 0))

        val create = ShoppingItemOp(
            opId = UUID.randomUUID(), id = itemId, fields = listOf("listId", "name"), listId = listId, name = "Milk", quantityDelta = 3
        )
        val created = OpRules.apply(null, create, now = 0)!!
        assertEquals(3, created.quantity)
        assertEquals(listId.toString(), created.listId)
    }

    @Test
    fun onlyNamedFieldsChange() {
        val op = ShoppingItemOp(opId = UUID.randomUUID(), id = itemId, fields = listOf("isBought"), isBought = true, name = "ignored")
        val result = OpRules.apply(item, op, now = 0)!!
        assertTrue(result.isBought)
        assertEquals("Milk", result.name)
    }

    @Test
    fun fieldCanBeClearedExplicitly() {
        val withStore = item.copy(storeId = UUID.randomUUID().toString())
        val op = ShoppingItemOp(opId = UUID.randomUUID(), id = itemId, fields = listOf("storeId"), storeId = null)
        assertNull(OpRules.apply(withStore, op, now = 0)!!.storeId)
    }

    @Test
    fun quantityIsADeltaAndNeverNegative() {
        val pantry = PantryItemEntity(id = itemId.toString(), householdId = "h", customName = "Eggs", quantity = 3)
        assertEquals(1, OpRules.apply(pantry, PantryItemOp(opId = UUID.randomUUID(), id = itemId, quantityDelta = -2), now = 0)!!.quantity)
        assertEquals(0, OpRules.apply(pantry, PantryItemOp(opId = UUID.randomUUID(), id = itemId, quantityDelta = -9), now = 0)!!.quantity)
    }

    @Test
    fun deletedRowsIgnoreLaterEdits() {
        val deleted = item.copy(isDeleted = true)
        val op = ShoppingItemOp(opId = UUID.randomUUID(), id = itemId, fields = listOf("name"), name = "Oat milk")
        assertNull(OpRules.apply(deleted, op, now = 0))
    }
}
