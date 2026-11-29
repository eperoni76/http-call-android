package com.httpcall.lights.widget

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.httpcall.lights.HttpCallLightsApp
import com.httpcall.lights.data.network.HttpLinkClient
import com.httpcall.lights.data.storage.LocalStorageRepository
import java.util.concurrent.TimeUnit

class LightWidgetSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? HttpCallLightsApp
        val repo = app?.repository ?: LocalStorageRepository(applicationContext)
        val client = app?.httpClient ?: HttpLinkClient()

        val snapshot = repo.currentSnapshot()
        val boundItemIds = snapshot.widgetBindings.values.distinct()
        if (boundItemIds.isEmpty()) {
            return Result.success()
        }

        for (itemId in boundItemIds) {
            val item = repo.getItemById(itemId) ?: continue
            if (item.readUrl.isBlank()) continue
            val readResult = client.readLightState(item.readUrl, item.httpMethod)
            repo.updateItemState(item.id, readResult.state, readResult.message)
            LightSwitchWidgetProvider.updateWidgetsForItem(applicationContext, item.id)
        }

        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "light_widget_periodic_sync"

        fun schedulePeriodicSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<LightWidgetSyncWorker>(
                15, TimeUnit.MINUTES
            )
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
