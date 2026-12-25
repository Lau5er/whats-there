package de.lau5er.whatsthere.network

import kotlinx.browser.localStorage
import kotlinx.browser.window
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.w3c.dom.StorageEvent

actual fun createKeyValueStore(): KeyValueStore = LocalStorageStore

// Readable by any script on the page (tokens included); the page loads no third-party scripts.
private object LocalStorageStore : KeyValueStore {
    private const val PREFIX = "whatsthere."
    private val changed = MutableSharedFlow<String>(extraBufferCapacity = 64)

    init {
        // Sign-in or sign-out in another tab.
        window.addEventListener("storage") { event ->
            (event as StorageEvent).key?.takeIf { it.startsWith(PREFIX) }?.let { changed.tryEmit(it.removePrefix(PREFIX)) }
        }
    }

    override fun get(key: String): String? = localStorage.getItem(PREFIX + key)

    override fun putAll(values: Map<String, String?>) {
        values.forEach { (key, value) ->
            if (value == null) localStorage.removeItem(PREFIX + key) else localStorage.setItem(PREFIX + key, value)
        }
        values.keys.forEach { changed.tryEmit(it) }
    }

    override val changes: Flow<String> = changed.asSharedFlow()
}
