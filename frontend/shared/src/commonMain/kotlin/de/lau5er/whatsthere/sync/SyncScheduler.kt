package de.lau5er.whatsthere.sync

import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.data.ForeignAddition
import de.lau5er.whatsthere.resources.Res
import de.lau5er.whatsthere.resources.sync_failed
import kotlinx.coroutines.flow.Flow
import org.jetbrains.compose.resources.getString

// Background sync: WorkManager on Android (retries, also while the app is closed), coroutines in the browser.
expect object SyncScheduler {
    fun enqueueOneTime()
    fun enqueueManual(fullSync: Boolean)
    fun cancelSyncWork()
    // Android: every 15 minutes, also while the app is closed. Browser: nothing (syncs while open).
    fun schedulePeriodic()
    // A sync the user started (pull to refresh) is still running.
    val isManualSyncRunning: Flow<Boolean>
}

// One sync, with its outcome recorded for the banner. Returns what others added, or null when it failed.
suspend fun runSync(fullSync: Boolean): List<ForeignAddition>? {
    val app = AppContainer.instance
    if (app.session.accessToken == null) return emptyList()
    return app.sync.sync(fullSync).fold(
        onSuccess = {
            app.session.lastSyncError = null
            app.refreshSecurityAlerts()
            it
        },
        onFailure = {
            println("Sync failed: $it")
            app.session.lastSyncError = getString(Res.string.sync_failed)
            null
        }
    )
}
