package de.lau5er.whatsthere.data

import de.lau5er.whatsthere.network.model.NutritionDto
import io.ktor.http.HttpStatusCode
import de.lau5er.whatsthere.nowMillis
import de.lau5er.whatsthere.network.code

import de.lau5er.whatsthere.network.isSuccessful

import de.lau5er.whatsthere.network.bodyOrNull

import de.lau5er.whatsthere.data.local.ProductCacheDao
import de.lau5er.whatsthere.data.local.ProductCacheEntity
import de.lau5er.whatsthere.network.ApiFactory
import de.lau5er.whatsthere.network.model.ProductResponse
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration.Companion.days

// Product details: from memory, then the phone (younger than 30 days), then the server.
// Without a connection, older phone data is shown rather than nothing.
class ProductRepository(
    private val apiFactory: ApiFactory,
    private val cache: ProductCacheDao,
    private val now: () -> Long = ::nowMillis
) {
    suspend fun lookupByBarcode(barcode: String): Result<ProductInfo?> {
        memory.load()[barcode]?.let { return Result.success(it) }
        val stored = cache.get(barcode)
        val storedInfo = stored?.let { decode(it.json) }
        return if (stored == null || storedInfo == null || now() - stored.fetchedAt >= MAX_AGE) {
            fetchAndStore(barcode, storedInfo)
        } else {
            cache.touch(barcode, now())
            Result.success(remember(barcode, storedInfo))
        }
    }

    // Asks the server; offline, a stale cached entry is better than nothing.
    private suspend fun fetchAndStore(barcode: String, storedInfo: ProductInfo?): Result<ProductInfo?> =
        fetch(barcode).fold(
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

    private fun remember(barcode: String, info: ProductInfo) = info.also {
        while (true) {
            val current = memory.load()
            if (memory.compareAndSet(current, current + (barcode to it))) break
        }
    }

    private suspend fun fetch(barcode: String): Result<ProductResponse?> = resultOf {
        val response = apiFactory.productApi().getProduct(barcode)
        when {
            response.isSuccessful -> response.bodyOrNull()?.takeIf { it.name.isNotBlank() }
            response.code() == HttpStatusCode.NotFound.value -> null
            else -> error("Product lookup failed: HTTP ${response.code()}")
        }
    }

    private fun ProductResponse.toInfo() = ProductInfo(
        barcode = barcode,
        name = name,
        brand = brand,
        imageUrl = imageUrl,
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

        val MAX_AGE = 30.days.inWholeMilliseconds
        val KEEP_UNUSED = 60.days.inWholeMilliseconds
        val json = Json { ignoreUnknownKeys = true }
        @OptIn(ExperimentalAtomicApi::class)
        val memory = AtomicReference(emptyMap<String, ProductInfo>())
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
    val nutrition: NutritionDto? = null
)
