package de.lau5er.whatsthere.sync

import de.lau5er.whatsthere.R
import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.network.SessionStore

class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_FULL_SYNC = "full_sync"
        private const val TAG = "WhatsThereSync"
    }

    override suspend fun doWork(): Result {
        val sessionStore = SessionStore(applicationContext)
        val hasToken = sessionStore.getAccessToken() != null
        if (!hasToken) return Result.success()

        val fullSync = inputData.getBoolean(KEY_FULL_SYNC, false)
        val result = AppContainer.get(applicationContext).sync.sync(fullSync)

        return result.fold(
            onSuccess = { added ->
                sessionStore.lastSyncError = null
                if (!AppContainer.get(applicationContext).isInForeground) ListNotifications.show(applicationContext, added)
                Result.success()
            },
            onFailure = {
                Log.e(TAG, "Sync failed; WorkManager will retry", it)
                sessionStore.lastSyncError =
                    applicationContext.getString(R.string.sync_failed)
                Result.retry()
            }
        )
    }

}
