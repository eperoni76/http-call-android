package com.httpcall.lights

import android.app.Application
import com.httpcall.lights.data.network.HttpLinkClient
import com.httpcall.lights.data.storage.LocalStorageRepository
import com.httpcall.lights.widget.LightWidgetSyncCoordinator
import com.httpcall.lights.widget.LightWidgetSyncWorker

class HttpCallLightsApp : Application() {

    lateinit var repository: LocalStorageRepository
        private set

    lateinit var httpClient: HttpLinkClient
        private set

    override fun onCreate() {
        super.onCreate()
        repository = LocalStorageRepository(this)
        httpClient = HttpLinkClient()
        LightWidgetSyncWorker.schedulePeriodicSync(this)
        LightWidgetSyncCoordinator.registerSystemObservers(this)
    }
}
