package de.lau5er.whatsthere.sync

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import de.lau5er.whatsthere.data.SyncRepository
import de.lau5er.whatsthere.data.local.AppDatabase
import de.lau5er.whatsthere.network.ApiFactory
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

        val database = AppDatabase.getInstance(applicationContext)
        val repository = SyncRepository(
            database = database,
            shoppingDao = database.shoppingListItemDao(),
            pantryDao = database.pantryItemDao(),
            storeDao = database.storeDao(),
            sessionStore = sessionStore,
            apiFactory = ApiFactory(sessionStore)
        )

        val fullSync = inputData.getBoolean(KEY_FULL_SYNC, false)
        val result = if (fullSync) repository.fullSync() else repository.sync()

        return result.fold(
            onSuccess = {
                sessionStore.lastSyncError = null
                Result.success()
            },
            onFailure = {
                Log.e(TAG, "Sync failed; WorkManager will retry", it)
                sessionStore.lastSyncError =
                    "Sync failed. Your changes remain saved on this device and will be retried."
                Result.retry()
            }
        )
    }

}
