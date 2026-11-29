package com.httpcall.lights.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.httpcall.lights.HttpCallLightsApp
import com.httpcall.lights.data.model.AppDataSnapshot
import com.httpcall.lights.data.model.CustomHttpAction
import com.httpcall.lights.data.model.HttpLinkItem
import com.httpcall.lights.data.model.LinkBehaviorKind
import com.httpcall.lights.data.model.LinkType
import com.httpcall.lights.widget.LightSwitchWidgetProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as HttpCallLightsApp
    private val repository = app.repository
    private val httpClient = app.httpClient

    val snapshot: StateFlow<AppDataSnapshot> = repository.snapshot

    private val _busyItemIds = MutableStateFlow<Set<String>>(emptySet())
    val busyItemIds: StateFlow<Set<String>> = _busyItemIds.asStateFlow()

    private val _isRefreshingAll = MutableStateFlow(false)
    val isRefreshingAll: StateFlow<Boolean> = _isRefreshingAll.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _selectedTypeFilter = MutableStateFlow<String?>(null)
    val selectedTypeFilter: StateFlow<String?> = _selectedTypeFilter.asStateFlow()

    fun setTypeFilter(typeId: String?) {
        _selectedTypeFilter.value = typeId
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun refreshAllLights() {
        val current = repository.currentSnapshot()
        val typesById = current.linkTypes.associateBy { it.id }
        val readableItems = current.items.filter { item ->
            val kind = typesById[item.typeId]?.behaviorKind ?: LinkBehaviorKind.LIGHT_SWITCH
            kind == LinkBehaviorKind.LIGHT_SWITCH && item.readUrl.isNotBlank()
        }
        if (readableItems.isEmpty()) return

        viewModelScope.launch {
            _isRefreshingAll.value = true
            try {
                readableItems.map { item ->
                    async {
                        markBusy(item.id, true)
                        try {
                            val res = httpClient.readLightState(item.readUrl, item.httpMethod)
                            repository.updateItemState(item.id, res.state, res.message)
                            LightSwitchWidgetProvider.updateWidgetsForItem(app, item.id)
                        } finally {
                            markBusy(item.id, false)
                        }
                    }
                }.awaitAll()
            } finally {
                _isRefreshingAll.value = false
            }
        }
    }

    fun refreshItem(item: HttpLinkItem) {
        if (item.readUrl.isBlank()) {
            showMessage("Nessun link /read configurato per ${item.name}")
            return
        }
        viewModelScope.launch {
            markBusy(item.id, true)
            LightSwitchWidgetProvider.updateWidgetsForItem(app, item.id, isLoading = true)
            try {
                val result = httpClient.readLightState(item.readUrl, item.httpMethod)
                repository.updateItemState(item.id, result.state, result.message)
                LightSwitchWidgetProvider.updateWidgetsForItem(app, item.id, isLoading = false)
                if (!result.isSuccess) {
                    showMessage("${item.name}: ${result.message}")
                }
            } finally {
                markBusy(item.id, false)
            }
        }
    }

    fun switchLight(item: HttpLinkItem, desiredOn: Boolean? = null) {
        viewModelScope.launch {
            markBusy(item.id, true)
            LightSwitchWidgetProvider.updateWidgetsForItem(app, item.id, isLoading = true)
            try {
                val result = httpClient.switchLight(item, desiredOn)
                repository.updateItemState(item.id, result.state, result.message)
                LightSwitchWidgetProvider.updateWidgetsForItem(app, item.id, isLoading = false)
                if (!result.isSuccess) {
                    showMessage("${item.name}: ${result.message}")
                }
            } finally {
                markBusy(item.id, false)
            }
        }
    }

    fun executeCustomAction(item: HttpLinkItem, action: CustomHttpAction) {
        viewModelScope.launch {
            markBusy(item.id, true)
            try {
                val result = httpClient.executeCall(action.url, action.method)
                val msg = if (result.isSuccess) {
                    "${item.name} • ${action.label}: OK (${result.statusCode ?: 200})"
                } else {
                    "${item.name} • ${action.label}: ${result.errorMessage ?: "Errore"}"
                }
                repository.updateItemState(item.id, item.lastKnownState, msg)
                showMessage(msg)
            } finally {
                markBusy(item.id, false)
            }
        }
    }

    fun saveItem(item: HttpLinkItem) {
        repository.upsertItem(item)
        LightSwitchWidgetProvider.updateWidgetsForItem(app, item.id)
        if (item.readUrl.isNotBlank()) {
            refreshItem(item)
        }
    }

    fun importItems(items: List<HttpLinkItem>) {
        if (items.isEmpty()) return
        val existingByName = repository.currentSnapshot().items
            .associateBy { it.name.trim().lowercase() to it.typeId }

        var created = 0
        var updated = 0
        items.forEach { incoming ->
            val key = incoming.name.trim().lowercase() to incoming.typeId
            val existing = existingByName[key]
            if (existing != null) {
                repository.upsertItem(
                    incoming.copy(
                        id = existing.id,
                        lastKnownState = existing.lastKnownState,
                        lastStatusMessage = existing.lastStatusMessage,
                        lastUpdatedEpochMs = existing.lastUpdatedEpochMs
                    )
                )
                updated++
            } else {
                repository.upsertItem(incoming)
                created++
            }
        }

        LightSwitchWidgetProvider.updateAllWidgets(app)
        refreshAllLights()

        val msg = when {
            created > 0 && updated > 0 -> "Importati $created nuovi, $updated aggiornati"
            created == 1 -> "1 dispositivo importato da JSON"
            created > 1 -> "$created dispositivi importati da JSON"
            updated == 1 -> "1 dispositivo aggiornato da JSON"
            else -> "$updated dispositivi aggiornati da JSON"
        }
        showMessage(msg)
    }

    fun deleteItem(itemId: String) {
        repository.deleteItem(itemId)
        LightSwitchWidgetProvider.updateAllWidgets(app)
    }

    fun saveLinkType(linkType: LinkType) {
        repository.upsertLinkType(linkType)
    }

    fun deleteLinkType(typeId: String) {
        if (_selectedTypeFilter.value == typeId) {
            _selectedTypeFilter.value = null
        }
        repository.deleteLinkType(typeId)
    }

    private fun markBusy(itemId: String, busy: Boolean) {
        _busyItemIds.update { set ->
            if (busy) set + itemId else set - itemId
        }
    }
}
