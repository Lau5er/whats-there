package de.lau5er.whatsthere

import de.lau5er.whatsthere.data.isOwnPhoto
import de.lau5er.whatsthere.data.local.PantryItemEntity
import de.lau5er.whatsthere.data.local.ShoppingListItemEntity
import de.lau5er.whatsthere.data.pantryPhotoFor
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

class PantryPhotoTest {
    private fun pantry(id: String, name: String, barcode: String? = null) =
        PantryItemEntity(id = id, householdId = "h", customName = name, quantity = 1, barcode = barcode, imageUrl = "/api/v1/photos/$id")

    private fun shopping(name: String, barcode: String? = null, restockFor: String? = null) =
        ShoppingListItemEntity(id = "s", listId = "l", name = name, quantity = 1, barcode = barcode, restockForPantryItemId = restockFor)

    private val photos = listOf(pantry("screws", "Schrauben M4"), pantry("oats", "Haferflocken", barcode = "4000"), pantry("bulb", "Glühbirne"))

    @Test
    fun theRestockedItemWinsThenBarcodeThenName() {
        assertEquals("/api/v1/photos/bulb", pantryPhotoFor(shopping("Schrauben M4", restockFor = "bulb"), photos))
        assertEquals("/api/v1/photos/oats", pantryPhotoFor(shopping("Oats", barcode = "4000"), photos))
        assertEquals("/api/v1/photos/screws", pantryPhotoFor(shopping(" schrauben m4 "), photos))
        assertNull(pantryPhotoFor(shopping("Milch"), photos))
    }

    @Test
    fun onlyServerPhotosCountAsOwn() {
        assertTrue(isOwnPhoto("/api/v1/photos/0b9c8a52-1c1e-4c5e-9a39-2f0e4a8b7d11"))
        assertFalse(isOwnPhoto("https://images.openfoodfacts.org/images/products/400/front.jpg"))
        assertFalse(isOwnPhoto(null))
    }
}
