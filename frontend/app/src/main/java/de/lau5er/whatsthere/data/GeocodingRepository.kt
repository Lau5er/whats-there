package de.lau5er.whatsthere.data

import de.lau5er.whatsthere.network.ApiFactory
import de.lau5er.whatsthere.network.model.AddressSuggestion
import java.io.IOException

class GeocodingRepository(private val apiFactory: ApiFactory) {
    suspend fun autocomplete(text: String): Result<List<AddressSuggestion>> = try {
        val response = apiFactory.geocodingApi().autocompleteAddress(text)
        if (!response.isSuccessful) {
            Result.failure(IllegalStateException("Address search failed: HTTP ${response.code()}"))
        } else {
            val body = response.body()
            if (body == null) {
                Result.failure(IllegalStateException("Address search response was empty"))
            } else {
                Result.success(body.results)
            }
        }
    } catch (error: IOException) {
        Result.failure(error)
    }
}
