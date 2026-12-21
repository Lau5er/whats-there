package de.lau5er.whatsthere

import de.lau5er.whatsthere.data.SmartOrder
import de.lau5er.whatsthere.data.local.CheckoffEventEntity
import de.lau5er.whatsthere.ui.shopping.ShoppingItem
import org.junit.Assert.assertEquals
import org.junit.Test

class SmartOrderTest {
    private fun event(trip: String, key: String, position: Int) =
        CheckoffEventEntity(id = "$trip-$key", storeLocationId = "loc", itemKey = key, tripId = trip, position = position, isSent = true)

    private fun names(items: List<ShoppingItem>) = items.map { it.name }

    @Test
    fun followsTheLearnedOrderAndPutsUnknownAndBoughtItemsLast() {
        // Two trips: bread is always first, milk always last.
        val events = listOf(
            event("t1", "bread", 0), event("t1", "apples", 1), event("t1", "milk", 2),
            event("t2", "bread", 0), event("t2", "milk", 1)
        )
        val items = listOf(
            ShoppingItem(name = "Milk", quantity = 1),
            ShoppingItem(name = "Chocolate", quantity = 1),
            ShoppingItem(name = "Bread", quantity = 1, isBought = true),
            ShoppingItem(name = "Apples", quantity = 1)
        )

        assertEquals(listOf("Apples", "Milk", "Chocolate", "Bread"), names(SmartOrder.sort(items, events)))
    }

    @Test
    fun keepsTheOrderWithoutHistory() {
        val items = listOf(ShoppingItem(name = "B", quantity = 1), ShoppingItem(name = "A", quantity = 1))
        assertEquals(listOf("B", "A"), names(SmartOrder.sort(items, emptyList())))
    }

    @Test
    fun barcodeIdentifiesAnItemAcrossNames() {
        assertEquals("4001724033501", SmartOrder.itemKey("Milch 3,5%", "4001724033501"))
        assertEquals("oat milk", SmartOrder.itemKey("  Oat Milk ", null))
    }
}
