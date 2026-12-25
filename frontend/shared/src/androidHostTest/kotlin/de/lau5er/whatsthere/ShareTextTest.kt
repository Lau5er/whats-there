package de.lau5er.whatsthere

import de.lau5er.whatsthere.ui.shopping.ShoppingItem
import de.lau5er.whatsthere.ui.shopping.shareText
import org.junit.Assert.assertEquals
import org.junit.Test

class ShareTextTest {
    @Test
    fun listsOpenItemsByAisleWithQuantityAndNote() {
        val items = listOf(
            ShoppingItem(id = "1", name = "Milch", quantity = 2, category = "dairy"),
            ShoppingItem(id = "2", name = "Brot", quantity = 1, category = "bakery", note = "Vollkorn"),
            ShoppingItem(id = "3", name = "Butter", quantity = 1, category = "dairy", isBought = true),
            ShoppingItem(id = "4", name = "Kerzen", quantity = 3)
        )
        assertEquals(
            "Einkauf\n\nBakery\n• Brot – Vollkorn\n\nDairy\n• Milch (2)\n\nOther\n• Kerzen (3)",
            shareText("Einkauf", items) { it?.replaceFirstChar(Char::uppercase) ?: "Other" }
        )
    }
}
