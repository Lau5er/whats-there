package de.lau5er.whatsthere.data

import de.lau5er.whatsthere.network.ApiFactory
import kotlinx.coroutines.CancellationException

class ProductRepository(private val apiFactory: ApiFactory) {

    suspend fun lookupByBarcode(barcode: String): Result<ProductInfo?> = try {
        val response = apiFactory.productApi().getProduct(barcode)
        when {
            response.isSuccessful -> {
                val product = response.body()
                Result.success(
                    product?.takeIf { it.name.isNotBlank() }?.let {
                        ProductInfo(
                            barcode = it.barcode,
                            name = it.name,
                            brand = it.brand,
                            imageUrl = it.imageUrl?.toString(),
                            quantity = it.quantity,
                            nutriScore = it.nutriScore,
                            novaGroup = it.novaGroup,
                            environmentalScore = it.environmentalScore,
                            ingredients = it.ingredients,
                            allergens = it.allergens.orEmpty(),
                            category = it.category,
                            nutrition = it.nutrition
                        )
                    }
                )
            }
            response.code() == 404 -> Result.success(null)
            else -> Result.failure(IllegalStateException("Product lookup failed: HTTP ${response.code()}"))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}

data class ProductInfo(
    val barcode: String,
    val name: String,
    val brand: String?,
    val imageUrl: String?,
    val quantity: String? = null,
    val nutriScore: String? = null,
    val novaGroup: Int? = null,
    val environmentalScore: String? = null,
    val ingredients: String? = null,
    val allergens: List<String> = emptyList(),
    val category: String? = null,
    val nutrition: de.lau5er.whatsthere.network.model.NutritionDto? = null
)