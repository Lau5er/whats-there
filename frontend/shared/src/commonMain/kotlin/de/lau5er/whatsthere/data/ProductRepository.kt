package de.lau5er.whatsthere.data

import de.lau5er.whatsthere.data.local.ProductCacheDao
import de.lau5er.whatsthere.data.local.ProductCacheEntity
import de.lau5er.whatsthere.network.ApiFactory
import de.lau5er.whatsthere.network.model.ProductResponse
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

// Product details: from memory, then the phone (younger than 30 days), then the server.
// Without a connection, older phone data is shown rather than nothing.
class ProductRepository(
    private val apiFactory: ApiFactory,
    private val cache: ProductCacheDao,
    private val now: () -> Long = System::currentTimeMillis
) {
    suspend fun lookupByBarcode(barcode: String): Result<ProductInfo?> {
        memory[barcode]?.let { return Result.success(it) }
        val stored = cache.get(barcode)
        val storedInfo = stored?.let { decode(it.json) }
        if (stored != null && storedInfo != null && now() - stored.fetchedAt < MAX_AGE) {
            cache.touch(barcode, now())
            return Result.success(remember(barcode, storedInfo))
        }
        return fetch(barcode).fold(
            onSuccess = { response ->
                val info = response?.toInfo()
                if (info != null) {
                    cache.upsert(ProductCacheEntity(barcode, encode(info), now(), now()))
                    cache.prune(now() - KEEP_UNUSED)
                }
                Result.success(info?.let { remember(barcode, it) })
            },
            onFailure = { error -> storedInfo?.let { Result.success(remember(barcode, it)) } ?: Result.failure(error) }
        )
    }

    private fun remember(barcode: String, info: ProductInfo) = info.also { memory[barcode] = it }

    private suspend fun fetch(barcode: String): Result<ProductResponse?> = try {
        val response = apiFactory.productApi().getProduct(barcode)
        when {
            response.isSuccessful -> Result.success(response.body()?.takeIf { it.name.isNotBlank() })
            response.code() == 404 -> Result.success(null)
            else -> Result.failure(IllegalStateException("Product lookup failed: HTTP ${response.code()}"))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun ProductResponse.toInfo() = ProductInfo(
        barcode = barcode,
        name = name,
        brand = brand,
        imageUrl = imageUrl?.toString(),
        quantity = quantity,
        nutriScore = nutriScore,
        novaGroup = novaGroup,
        environmentalScore = environmentalScore,
        ingredients = ingredients,
        allergens = allergens.orEmpty(),
        category = category,
        nutrition = nutrition
    )

    internal companion object {
        fun encode(info: ProductInfo): String = json.encodeToString(ProductInfo.serializer(), info)

        // A row from an older app version that no longer parses is simply fetched again.
        fun decode(stored: String): ProductInfo? = runCatching { json.decodeFromString(ProductInfo.serializer(), stored) }.getOrNull()

        val MAX_AGE = TimeUnit.DAYS.toMillis(30)
        val KEEP_UNUSED = TimeUnit.DAYS.toMillis(60)
        val json = Json { ignoreUnknownKeys = true }
        val memory = ConcurrentHashMap<String, ProductInfo>()
    }
}

@Serializable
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