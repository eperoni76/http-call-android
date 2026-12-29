package com.httpcall.lights.widget

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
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
 * 1. Non-wakeup AlarmManager (ELAPSED_REALTIME) self-rescheduling poll every 15s while
 *    the screen is ON. Because it delivers an explicit broadcast to the manifest-declared
 *    LightSwitchWidgetProvider, Android unfreezes the cached process on Android 12–16
 *    (solving the Cached Apps Freezer issue that suspends in-process coroutines).
 *    While the screen is OFF, ELAPSED_REALTIME never wakes the CPU (zero battery drain),
 *    and any overdue alarm fires immediately as soon as the user wakes the phone.
 * 2. Fast-path dynamic receiver for ACTION_SCREEN_ON / ACTION_USER_PRESENT / ACTION_SCREEN_OFF
 *    and network availability when the process is already awake.
 * 3. Backed by WorkManager periodic sync (every 15 min) as a safety net to re-arm alarms
 *    after OEM process kills or reboot.
 */
object LightWidgetSyncCoordinator {

    private const val SCREEN_ON_POLL_INTERVAL_MS = 15_000L
    private const val SCREEN_OFF_STANDBY_INTERVAL_MS = 60_000L
    private const val MIN_SYNC_GAP_MS = 4_000L
    private const val POLL_ALARM_REQUEST_CODE = 44_109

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
                            scheduleNextPollAlarm(appContext, SCREEN_ON_POLL_INTERVAL_MS)
                        }
                    }
                    Intent.ACTION_SCREEN_OFF -> {
                        stopActiveSync()
                        if (hasPlacedWidgets(appContext)) {
                            // Non-wakeup standby alarm: will not wake the sleeping CPU,
                            // but fires right away the next time the user turns on the screen.
                            scheduleNextPollAlarm(appContext, SCREEN_OFF_STANDBY_INTERVAL_MS)
                        }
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
                                scheduleNextPollAlarm(appContext, SCREEN_ON_POLL_INTERVAL_MS)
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
        if (!hasPlacedWidgets(appContext)) {
            stopActiveSync()
            cancelPollAlarm(appContext)
            return
        }

        if (isScreenInteractive(appContext)) {
            startActivePolling(appContext)
            scheduleNextPollAlarm(appContext, SCREEN_ON_POLL_INTERVAL_MS)
        } else {
            stopActiveSync()
            scheduleNextPollAlarm(appContext, SCREEN_OFF_STANDBY_INTERVAL_MS)
        }
    }

    fun stopActiveSync() {
        synchronized(pollLock) {
            activePollJob?.cancel()
            activePollJob = null
        }
    }

    fun scheduleNextPollAlarm(
        context: Context,
        delayMs: Long = SCREEN_ON_POLL_INTERVAL_MS
    ) {
        val appContext = context.applicationContext
        if (!hasPlacedWidgets(appContext)) {
            cancelPollAlarm(appContext)
            return
        }

        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = buildPollAlarmPendingIntent(appContext)
        val triggerAt = SystemClock.elapsedRealtime() + delayMs

        try {
            val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                alarmManager.canScheduleExactAlarms()
            if (canExact) {
                alarmManager.setExact(
                    AlarmManager.ELAPSED_REALTIME,
                    triggerAt,
                    pendingIntent
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME,
                    triggerAt,
                    pendingIntent
                )
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME,
                triggerAt,
                pendingIntent
            )
        } catch (_: Exception) {
            // Ignore unexpected OEM alarm manager failures
        }
    }

    fun cancelPollAlarm(context: Context) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        alarmManager.cancel(buildPollAlarmPendingIntent(appContext))
    }

    /**
     * Invoked from LightSwitchWidgetProvider.onReceive (inside goAsync) when the
     * AlarmManager poll tick fires and unfreezes the app process.
     */
    suspend fun handlePollAlarm(context: Context) {
        val appContext = context.applicationContext
        if (!hasPlacedWidgets(appContext)) {
            stopActiveSync()
            cancelPollAlarm(appContext)
            return
        }

        if (isScreenInteractive(appContext)) {
            // Schedule next tick BEFORE doing network I/O so even if the call times out,
            // the polling chain is never broken.
            scheduleNextPollAlarm(appContext, SCREEN_ON_POLL_INTERVAL_MS)
            refreshAllBoundWidgets(appContext, force = true, forceRender = false)
            startActivePolling(appContext)
        } else {
            stopActiveSync()
            scheduleNextPollAlarm(appContext, SCREEN_OFF_STANDBY_INTERVAL_MS)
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
            cancelPollAlarm(appContext)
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
                            LightSwitchWidgetProvider.updateWidgetsForItem(
                                context = appContext,
                                itemId = item.id,
                                isLoading = false,
                                partialUpdate = false
                            )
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

    private fun buildPollAlarmPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, LightSwitchWidgetProvider::class.java).apply {
            action = LightSwitchWidgetProvider.ACTION_POLL_LIGHTS
        }
        return PendingIntent.getBroadcast(
            context,
            POLL_ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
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
