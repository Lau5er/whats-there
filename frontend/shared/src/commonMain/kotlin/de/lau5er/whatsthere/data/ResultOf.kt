package de.lau5er.whatsthere.data

import kotlin.coroutines.cancellation.CancellationException

// runCatching for coroutines: any failure becomes a Result, but cancellation still cancels
// (runCatching would swallow it and let a cancelled screen or sync carry on).
@Suppress("TooGenericExceptionCaught") // the one place where every failure is turned into a Result
inline fun <T> resultOf(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}
