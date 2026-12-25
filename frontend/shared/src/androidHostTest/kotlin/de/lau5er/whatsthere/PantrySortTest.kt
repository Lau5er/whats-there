package de.lau5er.whatsthere

import de.lau5er.whatsthere.ui.pantry.PantryItem
import de.lau5er.whatsthere.ui.pantry.PantrySort
import de.lau5er.whatsthere.ui.pantry.sortPantry
import org.junit.Assert.assertEquals
import org.junit.Test

class PantrySortTest {
    private fun item(name: String, quantity: Int) = PantryItem(id = name, name = name, quantity = quantity)
    private val items = listOf(item("Zucker", 1), item("milch", 3), item("Äpfel", 0), item("Brot", 3))

    @Test
    fun byNameIgnoresCaseAndSortsUmlautsWithTheirLetter() =
        assertEquals(listOf("Äpfel", "Brot", "milch", "Zucker"), sortPantry(items, PantrySort.Name).map { it.name })

    @Test
    fun byQuantityPutsWhatRunsLowFirstThenByName() =
        assertEquals(listOf("Äpfel", "Zucker", "Brot", "milch"), sortPantry(items, PantrySort.Quantity).map { it.name })

    @Test
    fun changingAQuantityKeepsTheNameOrder() {
        val more = items.map { if (it.name == "Brot") it.copy(quantity = 9) else it }
        assertEquals(sortPantry(items, PantrySort.Name).map { it.name }, sortPantry(more, PantrySort.Name).map { it.name })
    }
}
