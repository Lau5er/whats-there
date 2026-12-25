package de.lau5er.whatsthere.network

import kotlinx.browser.window
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import org.w3c.dom.events.Event

actual fun networkAvailability(): Flow<Boolean> = callbackFlow {
    val listener: (Event) -> Unit = { trySend(window.navigator.onLine) }
    trySend(window.navigator.onLine)
    window.addEventListener("online", listener)
    window.addEventListener("offline", listener)
    awaitClose {
        window.removeEventListener("online", listener)
        window.removeEventListener("offline", listener)
    }
}
