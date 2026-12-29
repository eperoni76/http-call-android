package com.httpcall.lights.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.httpcall.lights.HttpCallLightsApp
import com.httpcall.lights.MainActivity
import com.httpcall.lights.R
import com.httpcall.lights.data.model.HttpLinkItem
import com.httpcall.lights.data.model.LightState
import com.httpcall.lights.data.network.HttpLinkClient
import com.httpcall.lights.data.storage.LocalStorageRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class LightSwitchWidgetProvider : AppWidgetProvider() {

    private enum class WidgetSize(
        val layoutResId: Int,
        val hasSubtitle: Boolean = false
    ) {
        COMPACT_1X1(R.layout.widget_light_switch),
        COMPACT_WIDE_2X1(R.layout.widget_light_switch_compact_wide, hasSubtitle = true),
        WIDE_4X1(R.layout.widget_light_switch_wide, hasSubtitle = true),
        LARGE_2X2(R.layout.widget_light_switch_large)
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        LightWidgetSyncWorker.schedulePeriodicSync(context)
        LightWidgetSyncCoordinator.ensureActiveSyncRunning(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        LightWidgetSyncCoordinator.stopActiveSync()
        LightWidgetSyncCoordinator.cancelPollAlarm(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val repo = getRepository(context)

        // Immediately paint cached state so widget never looks blank
        for (widgetId in appWidgetIds) {
            val item = repo.getItemForWidget(widgetId)
            renderWidget(context, appWidgetManager, widgetId, item, isLoading = false)
        }

        LightWidgetSyncCoordinator.ensureActiveSyncRunning(context)

        // Refresh live state from /read in parallel in the background
        val pendingResult = goAsync()
        widgetScope.launch {
            try {
                LightWidgetSyncCoordinator.refreshAllBoundWidgets(
                    context = context,
                    force = true,
                    forceRender = true
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        val item = getRepository(context).getItemForWidget(appWidgetId)
        // Full update because resizing may switch between 1x1, 2x1, and 2x2 layouts
        renderWidget(
            context = context,
            appWidgetManager = appWidgetManager,
            appWidgetId = appWidgetId,
            item = item,
            isLoading = false,
            partialUpdate = false
        )
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        getRepository(context).unbindWidgets(appWidgetIds)
        LightWidgetSyncCoordinator.ensureActiveSyncRunning(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)

        when (intent.action) {
            ACTION_TOGGLE_LIGHT -> {
                val widgetId = intent.getIntExtra(
                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID
                )
                if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    val explicitChecked = if (
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        intent.hasExtra(RemoteViews.EXTRA_CHECKED)
                    ) {
                        intent.getBooleanExtra(RemoteViews.EXTRA_CHECKED, false)
                    } else {
                        null
                    }
                    handleToggleAction(context, widgetId, explicitChecked)
                }
            }
            ACTION_REFRESH_LIGHT -> {
                val widgetId = intent.getIntExtra(
                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID
                )
                if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    handleRefreshAction(context, widgetId)
                }
            }
            ACTION_PINNED_CALLBACK -> {
                val itemId = intent.getStringExtra(EXTRA_ITEM_ID) ?: return
                val widgetId = intent.getIntExtra(
                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID
                )
                if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    val repo = getRepository(context)
                    repo.bindWidget(widgetId, itemId)
                    val appWidgetManager = AppWidgetManager.getInstance(context)
                    renderWidget(
                        context = context,
                        appWidgetManager = appWidgetManager,
                        appWidgetId = widgetId,
                        item = repo.getItemById(itemId),
                        isLoading = false,
                        partialUpdate = false
                    )
                    handleRefreshAction(context, widgetId)
                    LightWidgetSyncCoordinator.ensureActiveSyncRunning(context)
                }
            }
            ACTION_POLL_LIGHTS -> {
                val pendingResult = goAsync()
                widgetScope.launch {
                    try {
                        LightWidgetSyncCoordinator.handlePollAlarm(context)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                LightWidgetSyncWorker.schedulePeriodicSync(context)
                LightWidgetSyncCoordinator.ensureActiveSyncRunning(context)
                val pendingResult = goAsync()
                widgetScope.launch {
                    try {
                        updateAllWidgets(context)
                        LightWidgetSyncCoordinator.refreshAllBoundWidgets(
                            context = context,
                            force = true,
                            forceRender = true
                        )
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    private fun handleToggleAction(
        context: Context,
        widgetId: Int,
        explicitChecked: Boolean?
    ) {
        val repo = getRepository(context)
        val client = getHttpClient(context)
        val appWidgetManager = AppWidgetManager.getInstance(context)
        val item = repo.getItemForWidget(widgetId) ?: return

        val desiredOn: Boolean? = explicitChecked ?: when (item.lastKnownState) {
            LightState.ON -> false
            LightState.OFF -> true
            LightState.UNKNOWN, LightState.OFFLINE -> null
        }
        val optimisticOn = desiredOn ?: (item.lastKnownState != LightState.ON)

        // Immediate tactile & animated feedback via partial update (preserves Switch slide animation)
        val linkedIds = repo.getWidgetIdsForItem(item.id).ifEmpty { listOf(widgetId) }
        linkedIds.forEach { id ->
            renderWidget(
                context = context,
                appWidgetManager = appWidgetManager,
                appWidgetId = id,
                item = item,
                isLoading = true,
                optimisticOn = optimisticOn,
                partialUpdate = true
            )
        }

        val pendingResult = goAsync()
        LightWidgetSyncCoordinator.beginToggle(item.id)
        LightWidgetSyncCoordinator.ensureActiveSyncRunning(context)
        widgetScope.launch {
            try {
                val result = client.switchLight(item, desiredOn = desiredOn)
                val updated = repo.updateItemState(item.id, result.state, result.message)
                linkedIds.forEach { id ->
                    renderWidget(
                        context = context,
                        appWidgetManager = appWidgetManager,
                        appWidgetId = id,
                        item = updated,
                        isLoading = false,
                        partialUpdate = true
                    )
                }
            } finally {
                LightWidgetSyncCoordinator.endToggle(item.id)
                pendingResult.finish()
            }
        }
    }

    private fun handleRefreshAction(context: Context, widgetId: Int) {
        val repo = getRepository(context)
        val client = getHttpClient(context)
        val appWidgetManager = AppWidgetManager.getInstance(context)
        val item = repo.getItemForWidget(widgetId) ?: return

        val linkedIds = repo.getWidgetIdsForItem(item.id).ifEmpty { listOf(widgetId) }
        linkedIds.forEach { id ->
            renderWidget(
                context = context,
                appWidgetManager = appWidgetManager,
                appWidgetId = id,
                item = item,
                isLoading = true,
                partialUpdate = true
            )
        }

        val pendingResult = goAsync()
        widgetScope.launch {
            try {
                val result = client.readLightState(item.readUrl, item.httpMethod)
                val updated = repo.updateItemState(item.id, result.state, result.message)
                linkedIds.forEach { id ->
                    renderWidget(
                        context = context,
                        appWidgetManager = appWidgetManager,
                        appWidgetId = id,
                        item = updated,
                        isLoading = false,
                        partialUpdate = true
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_TOGGLE_LIGHT = "com.httpcall.lights.widget.ACTION_TOGGLE_LIGHT"
        const val ACTION_REFRESH_LIGHT = "com.httpcall.lights.widget.ACTION_REFRESH_LIGHT"
        const val ACTION_PINNED_CALLBACK = "com.httpcall.lights.widget.ACTION_PINNED_CALLBACK"
        const val ACTION_POLL_LIGHTS = "com.httpcall.lights.widget.ACTION_POLL_LIGHTS"
        const val EXTRA_ITEM_ID = "extra_item_id"

        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        private fun resolveWidgetSize(
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ): WidgetSize {
            val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
            val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 140)
            val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 60)
            val maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, minHeight)
            return when {
                minWidth >= 110 && (minHeight >= 105 || maxHeight >= 125) -> WidgetSize.LARGE_2X2
                minWidth >= 230 -> WidgetSize.WIDE_4X1
                minWidth >= 110 -> WidgetSize.COMPACT_WIDE_2X1
                else -> WidgetSize.COMPACT_1X1
            }
        }

        fun updateWidgetsForItem(
            context: Context,
            itemId: String,
            isLoading: Boolean = false,
            partialUpdate: Boolean = true
        ) {
            val repo = getRepository(context)
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val item = repo.getItemById(itemId)
            val widgetIds = repo.getWidgetIdsForItem(itemId)
            for (widgetId in widgetIds) {
                renderWidget(
                    context = context,
                    appWidgetManager = appWidgetManager,
                    appWidgetId = widgetId,
                    item = item,
                    isLoading = isLoading,
                    partialUpdate = partialUpdate
                )
            }
        }

        fun updateAllWidgets(context: Context) {
            val repo = getRepository(context)
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, LightSwitchWidgetProvider::class.java)
            val widgetIds = appWidgetManager.getAppWidgetIds(component)
            for (widgetId in widgetIds) {
                val item = repo.getItemForWidget(widgetId)
                renderWidget(
                    context = context,
                    appWidgetManager = appWidgetManager,
                    appWidgetId = widgetId,
                    item = item,
                    isLoading = false,
                    partialUpdate = false
                )
            }
        }

        fun renderWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            item: HttpLinkItem?,
            isLoading: Boolean,
            optimisticOn: Boolean? = null,
            partialUpdate: Boolean = false
        ) {
            val size = resolveWidgetSize(appWidgetManager, appWidgetId)
            val views = RemoteViews(context.packageName, size.layoutResId)

            if (item == null) {
                views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.bg_widget_light_off)
                views.setViewVisibility(R.id.widget_bulb_icon, View.VISIBLE)
                views.setViewVisibility(R.id.widget_progress, View.GONE)
                views.setImageViewResource(R.id.widget_bulb_icon, R.drawable.ic_bulb_off)
                bindSwitchVisual(views, isOn = false)
                views.setTextViewText(R.id.widget_title, "Configura")
                views.setTextColor(R.id.widget_title, Color.parseColor("#CBD5E1"))

                if (size.hasSubtitle) {
                    views.setTextViewText(R.id.widget_subtitle, "Tocca per aprire")
                    views.setTextColor(R.id.widget_subtitle, Color.parseColor("#8A96AD"))
                }
                if (size == WidgetSize.LARGE_2X2) {
                    views.setImageViewResource(R.id.widget_bulb_halo, R.drawable.bg_bulb_halo_off)
                    views.setTextViewText(R.id.widget_status_badge, "NON CONFIG.")
                    views.setInt(R.id.widget_status_badge, "setBackgroundResource", R.drawable.bg_status_pill_off)
                    views.setTextColor(R.id.widget_status_badge, Color.parseColor("#9AA6BC"))
                }

                val openAppIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val openPending = PendingIntent.getActivity(
                    context,
                    appWidgetId,
                    openAppIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_root, openPending)
                appWidgetManager.updateAppWidget(appWidgetId, views)
                return
            }

            views.setTextViewText(R.id.widget_title, item.name)

            val isOn = optimisticOn ?: (item.lastKnownState == LightState.ON)
            bindSwitchVisual(views, isOn = isOn)

            when {
                isLoading -> {
                    val bgRes = when (optimisticOn) {
                        true -> R.drawable.bg_widget_light_on
                        false -> R.drawable.bg_widget_light_off
                        null -> R.drawable.bg_widget_light_loading
                    }
                    views.setInt(R.id.widget_root, "setBackgroundResource", bgRes)
                    views.setViewVisibility(R.id.widget_bulb_icon, View.GONE)
                    views.setViewVisibility(R.id.widget_progress, View.VISIBLE)
                    views.setTextColor(R.id.widget_title, Color.parseColor("#FFFFFF"))

                    if (size.hasSubtitle) {
                        views.setTextViewText(R.id.widget_subtitle, "Invio...")
                        views.setTextColor(R.id.widget_subtitle, Color.parseColor("#90CAF9"))
                    }
                    if (size == WidgetSize.LARGE_2X2) {
                        views.setImageViewResource(
                            R.id.widget_bulb_halo,
                            if (isOn) R.drawable.bg_bulb_halo_on else R.drawable.bg_bulb_halo_off
                        )
                        views.setTextViewText(R.id.widget_status_badge, "AGGIORNO...")
                        views.setInt(R.id.widget_status_badge, "setBackgroundResource", R.drawable.bg_status_pill_off)
                        views.setTextColor(R.id.widget_status_badge, Color.parseColor("#90CAF9"))
                    }
                }

                item.lastKnownState == LightState.ON -> {
                    views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.bg_widget_light_on)
                    views.setViewVisibility(R.id.widget_bulb_icon, View.VISIBLE)
                    views.setViewVisibility(R.id.widget_progress, View.GONE)
                    views.setImageViewResource(R.id.widget_bulb_icon, R.drawable.ic_bulb_on)
                    views.setTextColor(R.id.widget_title, Color.parseColor("#FFFDF5"))

                    if (size.hasSubtitle) {
                        views.setTextViewText(R.id.widget_subtitle, "● ACCESA")
                        views.setTextColor(R.id.widget_subtitle, Color.parseColor("#FFD54F"))
                    }
                    if (size == WidgetSize.LARGE_2X2) {
                        views.setImageViewResource(R.id.widget_bulb_halo, R.drawable.bg_bulb_halo_on)
                        views.setTextViewText(R.id.widget_status_badge, "● ACCESA")
                        views.setInt(R.id.widget_status_badge, "setBackgroundResource", R.drawable.bg_status_pill_on)
                        views.setTextColor(R.id.widget_status_badge, Color.parseColor("#FFD54F"))
                    }
                }

                item.lastKnownState == LightState.OFF -> {
                    views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.bg_widget_light_off)
                    views.setViewVisibility(R.id.widget_bulb_icon, View.VISIBLE)
                    views.setViewVisibility(R.id.widget_progress, View.GONE)
                    views.setImageViewResource(R.id.widget_bulb_icon, R.drawable.ic_bulb_off)
                    views.setTextColor(R.id.widget_title, Color.parseColor("#E2E8F0"))

                    if (size.hasSubtitle) {
                        views.setTextViewText(R.id.widget_subtitle, "○ SPENTA")
                        views.setTextColor(R.id.widget_subtitle, Color.parseColor("#8A96AD"))
                    }
                    if (size == WidgetSize.LARGE_2X2) {
                        views.setImageViewResource(R.id.widget_bulb_halo, R.drawable.bg_bulb_halo_off)
                        views.setTextViewText(R.id.widget_status_badge, "○ SPENTA")
                        views.setInt(R.id.widget_status_badge, "setBackgroundResource", R.drawable.bg_status_pill_off)
                        views.setTextColor(R.id.widget_status_badge, Color.parseColor("#9AA6BC"))
                    }
                }

                item.lastKnownState == LightState.OFFLINE -> {
                    views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.bg_widget_light_offline)
                    views.setViewVisibility(R.id.widget_bulb_icon, View.VISIBLE)
                    views.setViewVisibility(R.id.widget_progress, View.GONE)
                    views.setImageViewResource(R.id.widget_bulb_icon, R.drawable.ic_bulb_off)
                    views.setTextColor(R.id.widget_title, Color.parseColor("#FFCDD2"))

                    if (size.hasSubtitle) {
                        views.setTextViewText(R.id.widget_subtitle, "OFFLINE")
                        views.setTextColor(R.id.widget_subtitle, Color.parseColor("#EF9A9A"))
                    }
                    if (size == WidgetSize.LARGE_2X2) {
                        views.setImageViewResource(R.id.widget_bulb_halo, R.drawable.bg_bulb_halo_off)
                        views.setTextViewText(R.id.widget_status_badge, "OFFLINE")
                        views.setInt(R.id.widget_status_badge, "setBackgroundResource", R.drawable.bg_status_pill_off)
                        views.setTextColor(R.id.widget_status_badge, Color.parseColor("#EF9A9A"))
                    }
                }

                else -> {
                    views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.bg_widget_light_off)
                    views.setViewVisibility(R.id.widget_bulb_icon, View.VISIBLE)
                    views.setViewVisibility(R.id.widget_progress, View.GONE)
                    views.setImageViewResource(R.id.widget_bulb_icon, R.drawable.ic_bulb_off)
                    views.setTextColor(R.id.widget_title, Color.parseColor("#E2E8F0"))

                    if (size.hasSubtitle) {
                        views.setTextViewText(R.id.widget_subtitle, "STATO N/D")
                        views.setTextColor(R.id.widget_subtitle, Color.parseColor("#8A96AD"))
                    }
                    if (size == WidgetSize.LARGE_2X2) {
                        views.setImageViewResource(R.id.widget_bulb_halo, R.drawable.bg_bulb_halo_off)
                        views.setTextViewText(R.id.widget_status_badge, "STATO N/D")
                        views.setInt(R.id.widget_status_badge, "setBackgroundResource", R.drawable.bg_status_pill_off)
                        views.setTextColor(R.id.widget_status_badge, Color.parseColor("#9AA6BC"))
                    }
                }
            }

            // Clicking anywhere on the tile toggles the light
            val toggleIntent = Intent(context, LightSwitchWidgetProvider::class.java).apply {
                action = ACTION_TOGGLE_LIGHT
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            }
            val togglePending = PendingIntent.getBroadcast(
                context,
                appWidgetId * 10 + 1,
                toggleIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, togglePending)

            // On Android 12+, tapping the Switch itself plays the native slide animation immediately
            // and fires ACTION_TOGGLE_LIGHT with RemoteViews.EXTRA_CHECKED populated.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val switchPending = PendingIntent.getBroadcast(
                    context,
                    appWidgetId * 10 + 3,
                    toggleIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                )
                views.setOnCheckedChangeResponse(
                    R.id.widget_switch,
                    RemoteViews.RemoteResponse.fromPendingIntent(switchPending)
                )
            }

            if (size == WidgetSize.LARGE_2X2) {
                val refreshIntent = Intent(context, LightSwitchWidgetProvider::class.java).apply {
                    action = ACTION_REFRESH_LIGHT
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                }
                val refreshPending = PendingIntent.getBroadcast(
                    context,
                    appWidgetId * 10 + 2,
                    refreshIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_refresh_button, refreshPending)
            }

            if (partialUpdate) {
                appWidgetManager.partiallyUpdateAppWidget(appWidgetId, views)
            } else {
                appWidgetManager.updateAppWidget(appWidgetId, views)
            }
        }

        private fun bindSwitchVisual(views: RemoteViews, isOn: Boolean) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                views.setCompoundButtonChecked(R.id.widget_switch, isOn)
            } else {
                views.setImageViewResource(
                    R.id.widget_switch_fallback,
                    if (isOn) R.drawable.switch_fallback_on else R.drawable.switch_fallback_off
                )
            }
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
}
