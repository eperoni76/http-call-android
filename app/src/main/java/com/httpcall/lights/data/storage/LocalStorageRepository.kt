package com.httpcall.lights.data.storage

import android.content.Context
import android.content.SharedPreferences
import com.httpcall.lights.data.model.AppDataSnapshot
import com.httpcall.lights.data.model.DEFAULT_LIGHTS_TYPE_ID
import com.httpcall.lights.data.model.HttpLinkItem
import com.httpcall.lights.data.model.LightState
import com.httpcall.lights.data.model.LinkType
import com.httpcall.lights.data.model.defaultLightsType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

class LocalStorageRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val lock = Any()

    private val _snapshot = MutableStateFlow(loadFromDisk())
    val snapshot: StateFlow<AppDataSnapshot> = _snapshot.asStateFlow()

    fun currentSnapshot(): AppDataSnapshot = synchronized(lock) {
        val fresh = loadFromDisk()
        _snapshot.value = fresh
        fresh
    }

    fun getItemById(itemId: String): HttpLinkItem? =
        currentSnapshot().items.firstOrNull { it.id == itemId }

    fun getTypeById(typeId: String): LinkType? =
        currentSnapshot().linkTypes.firstOrNull { it.id == typeId }

    fun getItemForWidget(appWidgetId: Int): HttpLinkItem? {
        val snap = currentSnapshot()
        val itemId = snap.widgetBindings[appWidgetId] ?: return null
        return snap.items.firstOrNull { it.id == itemId }
    }

    fun getWidgetIdsForItem(itemId: String): List<Int> =
        currentSnapshot().widgetBindings
            .filterValues { it == itemId }
            .keys
            .toList()

    fun upsertItem(item: HttpLinkItem) = mutate { snap ->
        val existingIndex = snap.items.indexOfFirst { it.id == item.id }
        val updatedItems = if (existingIndex >= 0) {
            snap.items.toMutableList().apply { this[existingIndex] = item }
        } else {
            snap.items + item
        }
        snap.copy(items = updatedItems)
    }

    fun deleteItem(itemId: String) = mutate { snap ->
        snap.copy(
            items = snap.items.filterNot { it.id == itemId },
            widgetBindings = snap.widgetBindings.filterValues { it != itemId }
        )
    }

    fun updateItemState(
        itemId: String,
        state: LightState,
        statusMessage: String?,
        timestampMs: Long = System.currentTimeMillis()
    ): HttpLinkItem? {
        var updatedItem: HttpLinkItem? = null
        mutate { snap ->
            val updatedItems = snap.items.map { item ->
                if (item.id == itemId) {
                    item.copy(
                        lastKnownState = state,
                        lastStatusMessage = statusMessage,
                        lastUpdatedEpochMs = timestampMs
                    ).also { updatedItem = it }
                } else {
                    item
                }
            }
            snap.copy(items = updatedItems)
        }
        return updatedItem
    }

    fun upsertLinkType(linkType: LinkType) = mutate { snap ->
        val existingIndex = snap.linkTypes.indexOfFirst { it.id == linkType.id }
        val updatedTypes = if (existingIndex >= 0) {
            snap.linkTypes.toMutableList().apply { this[existingIndex] = linkType }
        } else {
            snap.linkTypes + linkType
        }
        snap.copy(linkTypes = updatedTypes)
    }

    fun deleteLinkType(typeId: String) = mutate { snap ->
        val target = snap.linkTypes.firstOrNull { it.id == typeId }
        if (target == null || target.isBuiltIn) {
            snap
        } else {
            snap.copy(
                linkTypes = snap.linkTypes.filterNot { it.id == typeId },
                items = snap.items.map { item ->
                    if (item.typeId == typeId) item.copy(typeId = DEFAULT_LIGHTS_TYPE_ID) else item
                }
            )
        }
    }

    fun bindWidget(appWidgetId: Int, itemId: String) = mutate { snap ->
        snap.copy(widgetBindings = snap.widgetBindings + (appWidgetId to itemId))
    }

    fun unbindWidgets(appWidgetIds: IntArray) = mutate { snap ->
        val toRemove = appWidgetIds.toSet()
        snap.copy(widgetBindings = snap.widgetBindings.filterKeys { it !in toRemove })
    }

    private fun mutate(transform: (AppDataSnapshot) -> AppDataSnapshot) {
        synchronized(lock) {
            val current = loadFromDisk()
            val updated = ensureDefaultType(transform(current))
            saveToDisk(updated)
            _snapshot.value = updated
        }
    }

    private fun loadFromDisk(): AppDataSnapshot {
        val raw = prefs.getString(KEY_SNAPSHOT, null) ?: return AppDataSnapshot()
        return try {
            ensureDefaultType(json.decodeFromString(AppDataSnapshot.serializer(), raw))
        } catch (_: Exception) {
            AppDataSnapshot()
        }
    }

    private fun saveToDisk(snapshot: AppDataSnapshot) {
        val serialized = json.encodeToString(AppDataSnapshot.serializer(), snapshot)
        prefs.edit().putString(KEY_SNAPSHOT, serialized).commit()
    }

    private fun ensureDefaultType(snapshot: AppDataSnapshot): AppDataSnapshot {
        val hasDefault = snapshot.linkTypes.any { it.id == DEFAULT_LIGHTS_TYPE_ID }
        return if (hasDefault) {
            snapshot
        } else {
            snapshot.copy(linkTypes = listOf(defaultLightsType()) + snapshot.linkTypes)
        }
    }

    companion object {
        private const val PREFS_NAME = "http_call_lights_store"
        private const val KEY_SNAPSHOT = "snapshot_v1"
    }
}
