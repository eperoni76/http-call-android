package com.httpcall.lights.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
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

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val repo = getRepository(context)
        val client = getHttpClient(context)

        // Immediately paint cached state so widget never looks blank
        for (widgetId in appWidgetIds) {
            val item = repo.getItemForWidget(widgetId)
            renderWidget(context, appWidgetManager, widgetId, item, isLoading = false)
        }

        // Refresh live state from /read in the background
        val pendingResult = goAsync()
        widgetScope.launch {
            try {
                val refreshedItems = mutableSetOf<String>()
                for (widgetId in appWidgetIds) {
                    val item = repo.getItemForWidget(widgetId) ?: continue
                    if (item.readUrl.isNotBlank() && refreshedItems.add(item.id)) {
                        val readRes = client.readLightState(item.readUrl, item.httpMethod)
                        repo.updateItemState(item.id, readRes.state, readRes.message)
                    }
                    val updatedItem = repo.getItemById(item.id)
                    renderWidget(context, appWidgetManager, widgetId, updatedItem, isLoading = false)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        getRepository(context).unbindWidgets(appWidgetIds)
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
                    handleToggleAction(context, widgetId)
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
                    renderWidget(context, appWidgetManager, widgetId, repo.getItemById(itemId), isLoading = false)
                    handleRefreshAction(context, widgetId)
                }
            }
        }
    }

    private fun handleToggleAction(context: Context, widgetId: Int) {
        val repo = getRepository(context)
        val client = getHttpClient(context)
        val appWidgetManager = AppWidgetManager.getInstance(context)
        val item = repo.getItemForWidget(widgetId) ?: return

        // Immediate tactile feedback
        val linkedIds = repo.getWidgetIdsForItem(item.id).ifEmpty { listOf(widgetId) }
        linkedIds.forEach { id ->
            renderWidget(context, appWidgetManager, id, item, isLoading = true)
        }

        val pendingResult = goAsync()
        widgetScope.launch {
            try {
                val result = client.switchLight(item, desiredOn = null)
                val updated = repo.updateItemState(item.id, result.state, result.message)
                linkedIds.forEach { id ->
                    renderWidget(context, appWidgetManager, id, updated, isLoading = false)
                }
            } finally {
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
            renderWidget(context, appWidgetManager, id, item, isLoading = true)
        }

        val pendingResult = goAsync()
        widgetScope.launch {
            try {
                val result = client.readLightState(item.readUrl, item.httpMethod)
                val updated = repo.updateItemState(item.id, result.state, result.message)
                linkedIds.forEach { id ->
                    renderWidget(context, appWidgetManager, id, updated, isLoading = false)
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
        const val EXTRA_ITEM_ID = "extra_item_id"

        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun updateWidgetsForItem(context: Context, itemId: String, isLoading: Boolean = false) {
            val repo = getRepository(context)
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val item = repo.getItemById(itemId)
            val widgetIds = repo.getWidgetIdsForItem(itemId)
            for (widgetId in widgetIds) {
                renderWidget(context, appWidgetManager, widgetId, item, isLoading = isLoading)
            }
        }

        fun updateAllWidgets(context: Context) {
            val repo = getRepository(context)
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, LightSwitchWidgetProvider::class.java)
            val widgetIds = appWidgetManager.getAppWidgetIds(component)
            for (widgetId in widgetIds) {
                val item = repo.getItemForWidget(widgetId)
                renderWidget(context, appWidgetManager, widgetId, item, isLoading = false)
            }
        }

        fun renderWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            item: HttpLinkItem?,
            isLoading: Boolean
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_light_switch)

            if (item == null) {
                views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.bg_widget_light_off)
                views.setImageViewResource(R.id.widget_bulb_halo, R.drawable.bg_bulb_halo_off)
                views.setImageViewResource(R.id.widget_bulb_icon, R.drawable.ic_bulb_off)
                views.setTextViewText(R.id.widget_status_badge, "NON CONFIG.")
                views.setInt(R.id.widget_status_badge, "setBackgroundResource", R.drawable.bg_status_pill_off)
                views.setTextColor(R.id.widget_status_badge, Color.parseColor("#9AA6BC"))
                views.setTextViewText(R.id.widget_title, "Tocca per configurare")
                views.setTextColor(R.id.widget_title, Color.parseColor("#CBD5E1"))
                views.setTextViewText(R.id.widget_subtitle, "Apri app")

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

            when {
                isLoading -> {
                    views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.bg_widget_light_loading)
                    views.setImageViewResource(
                        R.id.widget_bulb_halo,
                        if (item.lastKnownState == LightState.ON) R.drawable.bg_bulb_halo_on else R.drawable.bg_bulb_halo_off
                    )
                    views.setImageViewResource(
                        R.id.widget_bulb_icon,
                        if (item.lastKnownState == LightState.ON) R.drawable.ic_bulb_on else R.drawable.ic_bulb_off
                    )
                    views.setTextViewText(R.id.widget_status_badge, "AGGIORNO...")
                    views.setInt(R.id.widget_status_badge, "setBackgroundResource", R.drawable.bg_status_pill_off)
                    views.setTextColor(R.id.widget_status_badge, Color.parseColor("#90CAF9"))
                    views.setTextColor(R.id.widget_title, Color.parseColor("#FFFFFF"))
                    views.setTextViewText(R.id.widget_subtitle, "Invio comando...")
                    views.setTextColor(R.id.widget_subtitle, Color.parseColor("#90CAF9"))
                }

                item.lastKnownState == LightState.ON -> {
                    views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.bg_widget_light_on)
                    views.setImageViewResource(R.id.widget_bulb_halo, R.drawable.bg_bulb_halo_on)
                    views.setImageViewResource(R.id.widget_bulb_icon, R.drawable.ic_bulb_on)
                    views.setTextViewText(R.id.widget_status_badge, "● ACCESA")
                    views.setInt(R.id.widget_status_badge, "setBackgroundResource", R.drawable.bg_status_pill_on)
                    views.setTextColor(R.id.widget_status_badge, Color.parseColor("#FFD54F"))
                    views.setTextColor(R.id.widget_title, Color.parseColor("#FFFDF5"))
                    views.setTextViewText(R.id.widget_subtitle, "Tocca per spegnere")
                    views.setTextColor(R.id.widget_subtitle, Color.parseColor("#FFCA28"))
                }

                item.lastKnownState == LightState.OFF -> {
                    views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.bg_widget_light_off)
                    views.setImageViewResource(R.id.widget_bulb_halo, R.drawable.bg_bulb_halo_off)
                    views.setImageViewResource(R.id.widget_bulb_icon, R.drawable.ic_bulb_off)
                    views.setTextViewText(R.id.widget_status_badge, "○ SPENTA")
                    views.setInt(R.id.widget_status_badge, "setBackgroundResource", R.drawable.bg_status_pill_off)
                    views.setTextColor(R.id.widget_status_badge, Color.parseColor("#9AA6BC"))
                    views.setTextColor(R.id.widget_title, Color.parseColor("#E2E8F0"))
                    views.setTextViewText(R.id.widget_subtitle, "Tocca per accendere")
                    views.setTextColor(R.id.widget_subtitle, Color.parseColor("#7D8AA3"))
                }

                item.lastKnownState == LightState.OFFLINE -> {
                    views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.bg_widget_light_offline)
                    views.setImageViewResource(R.id.widget_bulb_halo, R.drawable.bg_bulb_halo_off)
                    views.setImageViewResource(R.id.widget_bulb_icon, R.drawable.ic_bulb_off)
                    views.setTextViewText(R.id.widget_status_badge, "OFFLINE")
                    views.setInt(R.id.widget_status_badge, "setBackgroundResource", R.drawable.bg_status_pill_off)
                    views.setTextColor(R.id.widget_status_badge, Color.parseColor("#EF9A9A"))
                    views.setTextColor(R.id.widget_title, Color.parseColor("#F1F5F9"))
                    views.setTextViewText(R.id.widget_subtitle, "Tocca per riprovare")
                    views.setTextColor(R.id.widget_subtitle, Color.parseColor("#EF9A9A"))
                }

                else -> {
                    views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.bg_widget_light_off)
                    views.setImageViewResource(R.id.widget_bulb_halo, R.drawable.bg_bulb_halo_off)
                    views.setImageViewResource(R.id.widget_bulb_icon, R.drawable.ic_bulb_off)
                    views.setTextViewText(R.id.widget_status_badge, "STATO N/D")
                    views.setInt(R.id.widget_status_badge, "setBackgroundResource", R.drawable.bg_status_pill_off)
                    views.setTextColor(R.id.widget_status_badge, Color.parseColor("#9AA6BC"))
                    views.setTextColor(R.id.widget_title, Color.parseColor("#E2E8F0"))
                    views.setTextViewText(R.id.widget_subtitle, "Tocca per commutare")
                    views.setTextColor(R.id.widget_subtitle, Color.parseColor("#7D8AA3"))
                }
            }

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

            appWidgetManager.updateAppWidget(appWidgetId, views)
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
