package de.lau5er.whatsthere.data

import de.lau5er.whatsthere.network.code

import de.lau5er.whatsthere.network.isSuccessful

import de.lau5er.whatsthere.network.bodyOrNull

import de.lau5er.whatsthere.network.ApiFactory
import de.lau5er.whatsthere.network.model.AddressSuggestion

class GeocodingRepository(private val apiFactory: ApiFactory) {
    suspend fun autocomplete(text: String): Result<List<AddressSuggestion>> = resultOf {
        val response = apiFactory.geocodingApi().autocompleteAddress(text)
        check(response.isSuccessful) { "Address search failed: HTTP ${response.code()}" }
        checkNotNull(response.bodyOrNull()) { "Address search response was empty" }.results
    }
}
