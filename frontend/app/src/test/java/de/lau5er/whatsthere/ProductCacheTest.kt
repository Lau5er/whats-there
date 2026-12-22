package de.lau5er.whatsthere

import de.lau5er.whatsthere.data.ProductInfo
import de.lau5er.whatsthere.data.ProductRepository
import de.lau5er.whatsthere.network.model.NutritionDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProductCacheTest {
    @Test
    fun productDetailsSurviveTheRoundTripThroughThePhoneCache() {
        val info = ProductInfo(
            barcode = "3017620422003", name = "Nutella", brand = "Ferrero", imageUrl = "https://images.example/n.jpg",
            nutriScore = "e", novaGroup = 4, allergens = listOf("milk", "nuts"), category = "snacks",
            nutrition = NutritionDto(energyKcal = 539.0, sugars = 56.3)
        )
        assertEquals(info, ProductRepository.decode(ProductRepository.encode(info)))
    }

    @Test
    fun unreadableRowsCountAsNotCached() {
        assertNull(ProductRepository.decode("{not json"))
    }
}
