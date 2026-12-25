package de.lau5er.whatsthere.network

import io.ktor.http.HttpHeaders
import de.lau5er.whatsthere.network.infrastructure.HttpResponse
import io.ktor.client.statement.bodyAsText

// Retrofit-style accessors on the generated client's responses.
val HttpResponse<*>.isSuccessful: Boolean get() = success

fun HttpResponse<*>.code(): Int = status

// The parsed body of a successful response; null for errors (their body is not a T).
suspend fun <T : Any> HttpResponse<T>.bodyOrNull(): T? = if (success) body() else null

suspend fun HttpResponse<*>.errorText(): String = response.bodyAsText()

// How long the server asks us to wait before trying again (sent with 429 Too Many Requests).
fun HttpResponse<*>.retryAfterSeconds(): Long? = response.headers[HttpHeaders.RetryAfter]?.trim()?.toLongOrNull()
