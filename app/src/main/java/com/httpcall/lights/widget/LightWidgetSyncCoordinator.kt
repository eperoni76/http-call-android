package com.httpcall.lights.widget

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.httpcall.lights.HttpCallLightsApp
import com.httpcall.lights.data.model.LightState
import com.httpcall.lights.data.network.HttpLinkClient
import com.httpcall.lights.data.storage.LocalStorageRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Keeps Home Screen light widgets synchronized automatically with external changes
 * (for example, lights switched from physical wall switches):
 *
 * 1. Immediate parallel refresh on screen wake / unlock (ACTION_SCREEN_ON / ACTION_USER_PRESENT).
 * 2. Lightweight 15s polling loop ONLY while the screen is interactive and widgets exist
 *    (automatically paused on ACTION_SCREEN_OFF so battery usage when idle is zero).
 * 3. Immediate refresh when network connectivity becomes available.
 * 4. Backed by WorkManager periodic sync (every 15 min) to recover after OS process kills.
 */
object LightWidgetSyncCoordinator {

    private const val SCREEN_ON_POLL_INTERVAL_MS = 15_000L
    private const val MIN_SYNC_GAP_MS = 4_000L

    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val observersRegistered = AtomicBoolean(false)
    private val isSyncing = AtomicBoolean(false)
    private val lastSyncEpochMs = AtomicLong(0L)
    private val inFlightToggles = ConcurrentHashMap.newKeySet<String>()

    private val pollLock = Any()
    @Volatile
    private var activePollJob: Job? = null

    fun registerSystemObservers(application: Application) {
        if (!observersRegistered.compareAndSet(false, true)) return
        val appContext = application.applicationContext

        val screenReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_SCREEN_ON,
                    Intent.ACTION_USER_PRESENT -> {
                        if (hasPlacedWidgets(appContext)) {
                            triggerImmediateSync(appContext, force = false)
                            startActivePolling(appContext)
                        }
                    }
                    Intent.ACTION_SCREEN_OFF -> {
                        stopActiveSync()
                    }
                }
            }
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        ContextCompat.registerReceiver(
            appContext,
            screenReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        val connectivityManager =
            appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (connectivityManager != null) {
            try {
                connectivityManager.registerDefaultNetworkCallback(
                    object : ConnectivityManager.NetworkCallback() {
                        override fun onAvailable(network: Network) {
                            if (hasPlacedWidgets(appContext) && isScreenInteractive(appContext)) {
                                triggerImmediateSync(appContext, force = false)
                                startActivePolling(appContext)
                            }
                        }
                    }
                )
            } catch (_: Exception) {
                // Ignore if OS restricts network callback registration
            }
        }

        ensureActiveSyncRunning(appContext)
    }

    fun beginToggle(itemId: String) {
        inFlightToggles.add(itemId)
    }

    fun endToggle(itemId: String) {
        inFlightToggles.remove(itemId)
    }

    fun ensureActiveSyncRunning(context: Context) {
        val appContext = context.applicationContext
        if (hasPlacedWidgets(appContext) && isScreenInteractive(appContext)) {
            startActivePolling(appContext)
        } else {
            stopActiveSync()
        }
    }

    fun stopActiveSync() {
        synchronized(pollLock) {
            activePollJob?.cancel()
            activePollJob = null
        }
    }

    fun triggerImmediateSync(context: Context, force: Boolean = false) {
        val appContext = context.applicationContext
        syncScope.launch {
            refreshAllBoundWidgets(appContext, force = force, forceRender = false)
        }
    }

    suspend fun refreshAllBoundWidgets(
        context: Context,
        force: Boolean = false,
        forceRender: Boolean = false
    ) {
        val appContext = context.applicationContext
        val placedIds = getPlacedWidgetIds(appContext)
        if (placedIds.isEmpty()) {
            stopActiveSync()
            return
        }

        val now = System.currentTimeMillis()
        if (!force && (now - lastSyncEpochMs.get()) < MIN_SYNC_GAP_MS) {
            return
        }

        if (!isSyncing.compareAndSet(false, true)) {
            return
        }

        try {
            val repo = getRepository(appContext)
            val client = getHttpClient(appContext)
            val snapshot = repo.currentSnapshot()
            val placedIdSet = placedIds.toSet()

            val boundItemIds = snapshot.widgetBindings
                .filterKeys { it in placedIdSet }
                .values
                .distinct()

            if (boundItemIds.isEmpty()) return

            val itemsById = snapshot.items.associateBy { it.id }
            val itemsToRead = boundItemIds
                .mapNotNull { itemsById[it] }
                .filter { it.readUrl.isNotBlank() && it.id !in inFlightToggles }

            if (itemsToRead.isEmpty()) return

            coroutineScope {
                itemsToRead.map { item ->
                    async(Dispatchers.IO) {
                        val readRes = client.readLightState(item.readUrl, item.httpMethod)
                        // Never clobber an item that the user started toggling while /read was in-flight
                        if (item.id in inFlightToggles) return@async

                        val stateChanged = readRes.state != item.lastKnownState
                        val messageChanged = readRes.message != item.lastStatusMessage
                        if (stateChanged || messageChanged || item.lastKnownState == LightState.UNKNOWN) {
                            repo.updateItemState(item.id, readRes.state, readRes.message)
                        }
                        if (stateChanged || forceRender || item.lastKnownState == LightState.UNKNOWN) {
                            LightSwitchWidgetProvider.updateWidgetsForItem(appContext, item.id)
                        }
                    }
                }.awaitAll()
            }

            lastSyncEpochMs.set(System.currentTimeMillis())
        } finally {
            isSyncing.set(false)
        }
    }

    private fun startActivePolling(appContext: Context) {
        synchronized(pollLock) {
            if (activePollJob?.isActive == true) return
            activePollJob = syncScope.launch {
                while (isActive) {
                    delay(SCREEN_ON_POLL_INTERVAL_MS)
                    if (!isScreenInteractive(appContext) || !hasPlacedWidgets(appContext)) {
                        break
                    }
                    refreshAllBoundWidgets(appContext, force = false, forceRender = false)
                }
            }
        }
    }

    private fun getPlacedWidgetIds(context: Context): IntArray {
        val manager = AppWidgetManager.getInstance(context)
        val component = ComponentName(context, LightSwitchWidgetProvider::class.java)
        return manager.getAppWidgetIds(component)
    }

    private fun hasPlacedWidgets(context: Context): Boolean =
        getPlacedWidgetIds(context).isNotEmpty()

    private fun isScreenInteractive(context: Context): Boolean {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return powerManager?.isInteractive ?: true
    }

    private fun getRepository(context: Context): LocalStorageRepository {
        val app = context.applicationContext as? HttpCallLightsApp
        return app?.repository ?: LocalStorageRepository(context.applicationContext)
    }

    private fun getHttpClient(context: Context): HttpLinkClient {
        val app = context.applicationContext as? HttpCallLightsApp
        return app?.httpClient ?: HttpLinkClient()
    }
}
