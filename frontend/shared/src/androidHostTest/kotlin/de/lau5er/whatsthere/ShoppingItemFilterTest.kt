package de.lau5er.whatsthere

import de.lau5er.whatsthere.ui.shopping.ShoppingItem
import de.lau5er.whatsthere.ui.shopping.filterShoppingItems
import org.junit.Assert.assertEquals
import org.junit.Test

class ShoppingItemFilterTest {

    @Test
    fun selectedStoreShowsItsItemsAndGeneralItemsButHidesOtherStores() {
        val items = listOf(
            ShoppingItem(id = "general", name = "Bread", quantity = 1),
            ShoppingItem(id = "selected", name = "Milk", quantity = 1, storeId = "store-a", isGeneric = false),
            ShoppingItem(id = "other", name = "Cheese", quantity = 1, storeId = "store-b", isGeneric = false)
        )

        assertEquals(
            listOf("general", "selected"),
            filterShoppingItems(items, searchQuery = "", storeId = "store-a").map { it.id }
        )
    }

    @Test
    fun searchAndStoreFilterAreAppliedTogether() {
        val items = listOf(
            ShoppingItem(id = "generic-match", name = "Whole milk", quantity = 1),
            ShoppingItem(id = "store-match", name = "Milk", quantity = 1, storeId = "store-a", isGeneric = false),
            ShoppingItem(id = "wrong-store", name = "Milk", quantity = 1, storeId = "store-b", isGeneric = false)
        )

        assertEquals(
            listOf("generic-match", "store-match"),
            filterShoppingItems(items, searchQuery = "milk", storeId = "store-a").map { it.id }
        )
    }
}

class AutoScrollTargetTest {
    private fun item(id: String, bought: Boolean) = de.lau5er.whatsthere.ui.shopping.ShoppingItem(name = id, quantity = 1, id = id, isBought = bought)

    @org.junit.Test
    fun scrollsOnlyWhenEverythingAboveIsTicked() {
        val items = listOf(item("a", true), item("b", true), item("c", false), item("d", false))
        org.junit.Assert.assertEquals(1, de.lau5er.whatsthere.ui.shopping.autoScrollTarget(items, "b"))
        // Ticking "c" with "a" and "b" done scrolls to "c" ("d" is still open).
        org.junit.Assert.assertEquals(2, de.lau5er.whatsthere.ui.shopping.autoScrollTarget(items, "c"))
        // "c" is still open above "d": a gap, so no scrolling.
        org.junit.Assert.assertNull(de.lau5er.whatsthere.ui.shopping.autoScrollTarget(items, "d"))
        org.junit.Assert.assertNull(de.lau5er.whatsthere.ui.shopping.autoScrollTarget(items, "missing"))
    }

    @org.junit.Test
    fun closingTheGapScrollsToTheEndOfTheTickedBlock() {
        // 3 and 2 were ticked first; ticking 1 now scrolls to 3, the last ticked item before 4.
        val items = listOf(item("1", false), item("2", true), item("3", true), item("4", false))
        org.junit.Assert.assertEquals(2, de.lau5er.whatsthere.ui.shopping.autoScrollTarget(items, "1"))
    }
}
