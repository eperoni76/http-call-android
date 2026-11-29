package com.httpcall.lights.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.httpcall.lights.data.model.HttpLinkItem

object PinWidgetHelper {

    fun isPinSupported(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        return manager.isRequestPinAppWidgetSupported
    }

    /**
     * Requests the Android launcher to pin a pre-configured Light Switch widget
     * directly to the user's home screen for the given item.
     */
    fun requestPinLightWidget(context: Context, item: HttpLinkItem): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return false

        val provider = ComponentName(context, LightSwitchWidgetProvider::class.java)
        val callbackIntent = Intent(context, LightSwitchWidgetProvider::class.java).apply {
            action = LightSwitchWidgetProvider.ACTION_PINNED_CALLBACK
            putExtra(LightSwitchWidgetProvider.EXTRA_ITEM_ID, item.id)
        }
        val successCallback = PendingIntent.getBroadcast(
            context,
            item.id.hashCode(),
            callbackIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        return manager.requestPinAppWidget(provider, null, successCallback)
    }
}
