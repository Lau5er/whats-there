package de.lau5er.whatsthere

import de.lau5er.whatsthere.ui.shopping.ShoppingItem
import de.lau5er.whatsthere.ui.shopping.ShoppingRow
import de.lau5er.whatsthere.ui.shopping.shoppingRows
import org.junit.Assert.assertEquals
import org.junit.Test

class ShoppingRowsTest {
    private fun item(name: String, category: String?) = ShoppingItem(name = name, quantity = 1, id = name, category = category)

    @Test
    fun groupsByAisleInStoreOrderWithUncategorizedLast() {
        val rows = shoppingRows(listOf(item("Milk", "dairy"), item("Tape", null), item("Apples", "produce"), item("Cheese", "dairy")), grouped = true)
        assertEquals(
            listOf("header-produce", "Apples", "header-dairy", "Milk", "Cheese", "header-null", "Tape"),
            rows.map { it.key }
        )
    }

    @Test
    fun staysFlatWithoutCategoriesOrWhenNotGrouped() {
        val items = listOf(item("Milk", "dairy"), item("Apples", "produce"))
        assertEquals(listOf("Milk", "Apples"), shoppingRows(items, grouped = false).map { it.key })
        assertEquals(listOf("A", "B"), shoppingRows(listOf(item("A", null), item("B", null)), grouped = true).map { it.key })
    }
}
