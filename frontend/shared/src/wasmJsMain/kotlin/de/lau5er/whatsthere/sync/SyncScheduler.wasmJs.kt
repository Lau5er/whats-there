package de.lau5er.whatsthere.sync

import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

// Runs while the page is open; failed syncs are retried by the next one (at the latest within a minute).
actual object SyncScheduler {
    private val scope = MainScope()
    private val manualRunning = MutableStateFlow(false)

    actual fun enqueueOneTime() {
        scope.launch { runSync(fullSync = false) }
    }

    actual fun enqueueManual(fullSync: Boolean) {
        manualRunning.value = true
        scope.launch {
            try {
                runSync(fullSync)
            } finally {
                manualRunning.value = false
            }
        }
    }

    actual fun cancelSyncWork() {
        scope.coroutineContext.cancelChildren()
        manualRunning.value = false
    }

    // The page syncs while it is open (see main()); there is no background work in a browser.
    actual fun schedulePeriodic() = Unit

    actual val isManualSyncRunning: Flow<Boolean> = manualRunning
}
