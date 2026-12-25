package de.lau5er.whatsthere.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.get
import kotlin.time.Instant

class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_FULL_SYNC = "full_sync"
    }

    override suspend fun doWork(): Result {
        val app = AppContainer.get(applicationContext)
        val added = runSync(inputData.getBoolean(KEY_FULL_SYNC, false)) ?: return Result.retry()
        if (!app.isInForeground) {
            ListNotifications.show(applicationContext, added)
            // Each burst of wrong passwords notifies once; in the app the admin sees it as a dialog.
            val newest = app.securityAlerts.value.maxOfOrNull { it.last }
            if (newest != null && app.session.securityAlertNotified?.let(Instant::parse)?.let { newest > it } != false) {
                ListNotifications.showSecurity(applicationContext, app.securityAlerts.value)
                app.session.securityAlertNotified = newest.toString()
            }
        }
        return Result.success()
    }
}
