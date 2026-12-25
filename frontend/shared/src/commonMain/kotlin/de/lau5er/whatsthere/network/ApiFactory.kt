package de.lau5er.whatsthere.network

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import de.lau5er.whatsthere.network.api.AuthApi
import de.lau5er.whatsthere.network.api.AccountApi
import de.lau5er.whatsthere.network.api.AdminApi
import de.lau5er.whatsthere.network.api.GeocodingApi
import de.lau5er.whatsthere.network.api.HouseholdsApi
import de.lau5er.whatsthere.network.api.HealthApi
import de.lau5er.whatsthere.network.api.ProductsApi
import de.lau5er.whatsthere.network.api.SyncApi
import de.lau5er.whatsthere.network.infrastructure.Serializer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit

class ApiFactory(private val sessionStore: SessionStore) {

    // 1. Nutzt den vom OpenAPI-Generator vorkonfigurierten JSON-Parser (kennt UUIDs & Datum)
    private val json = Serializer.kotlinxSerializationJson

    // 2. Unauthentifizierter Basis-Client (für Login, Register, Health)
    private val baseClient = OkHttpClient()

    // Öffentliche APIs (nutzen baseClient, um Endlosschleifen beim Login zu verhindern)
    fun authApi(): AuthApi = createApi(baseClient, AuthApi::class.java)

    fun healthApi(): HealthApi = createApi(baseClient, HealthApi::class.java)

    // Geschützte APIs (hängen Access-Token an und machen Silent-Refresh bei 401)
    fun syncApi(): SyncApi = createApi(authenticatedClient(), SyncApi::class.java)

    fun productApi(): ProductsApi = createApi(authenticatedClient(), ProductsApi::class.java)

    fun geocodingApi(): GeocodingApi =
        createApi(authenticatedClient(), GeocodingApi::class.java)

    fun accountApi(): AccountApi = createApi(authenticatedClient(), AccountApi::class.java)

    fun householdsApi(): HouseholdsApi = createApi(authenticatedClient(), HouseholdsApi::class.java)

    fun adminApi(): AdminApi = createApi(authenticatedClient(), AdminApi::class.java)

    // Also used by MapLibre for map tiles from our server.
    fun authenticatedClient(): OkHttpClient {
        val plainAuthApi = createApi(baseClient, AuthApi::class.java)
        return baseClient.newBuilder()
            .addInterceptor(AuthInterceptor(sessionStore))
            .authenticator(TokenAuthenticator(sessionStore, plainAuthApi))
            .build()
    }

    private fun <T : Any> createApi(client: OkHttpClient, type: Class<T>): T =
        Retrofit.Builder()
            .baseUrl(sessionStore.getServerUrlBlocking().trimEnd('/') + "/")
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(type)
}