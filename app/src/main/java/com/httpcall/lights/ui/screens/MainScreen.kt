package com.httpcall.lights.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.httpcall.lights.data.model.CustomHttpAction
import com.httpcall.lights.data.model.DEFAULT_LIGHTS_TYPE_ID
import com.httpcall.lights.data.model.HttpLinkItem
import com.httpcall.lights.data.model.LightState
import com.httpcall.lights.data.model.LinkBehaviorKind
import com.httpcall.lights.data.model.LinkType
import com.httpcall.lights.ui.LinkTypeIcons
import com.httpcall.lights.ui.MainViewModel
import com.httpcall.lights.ui.dialogs.ItemEditorDialog
import com.httpcall.lights.ui.dialogs.JsonImportDialog
import com.httpcall.lights.ui.dialogs.LinkTypeEditorDialog
import com.httpcall.lights.ui.theme.AmberBright
import com.httpcall.lights.ui.theme.AmberGlow
import com.httpcall.lights.widget.PinWidgetHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val snapshot by viewModel.snapshot.collectAsState()
    val busyIds by viewModel.busyItemIds.collectAsState()
    val isRefreshingAll by viewModel.isRefreshingAll.collectAsState()
    val selectedFilter by viewModel.selectedTypeFilter.collectAsState()
    val snackbarMessage by viewModel.snackbarMessage.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }

    var showItemEditor by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<HttpLinkItem?>(null) }
    var deletingItem by remember { mutableStateOf<HttpLinkItem?>(null) }
    var showJsonImport by remember { mutableStateOf(false) }

    var showTypeEditor by remember { mutableStateOf(false) }
    var editingType by remember { mutableStateOf<LinkType?>(null) }
    var deletingType by remember { mutableStateOf<LinkType?>(null) }

    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    val typesById = remember(snapshot.linkTypes) {
        snapshot.linkTypes.associateBy { it.id }
    }

    val filteredItems = remember(snapshot.items, selectedFilter) {
        if (selectedFilter == null) snapshot.items
        else snapshot.items.filter { it.typeId == selectedFilter }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (selectedTab == 0) "HttpCall Lights" else "Tipologie di Link",
                            fontWeight = FontWeight.Bold
                        )
                        if (selectedTab == 0) {
                            Text(
                                text = "${snapshot.items.size} dispositivi salvati",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    if (selectedTab == 0) {
                        IconButton(onClick = { showJsonImport = true }) {
                            Icon(
                                imageVector = Icons.Rounded.FileUpload,
                                contentDescription = "Importa da JSON"
                            )
                        }
                        IconButton(
                            onClick = { viewModel.refreshAllLights() },
                            enabled = !isRefreshingAll
                        ) {
                            if (isRefreshingAll) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Aggiorna tutti gli stati"
                                )
                            }
                        }
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Rounded.Lightbulb, contentDescription = null) },
                    label = { Text("Dispositivi") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Rounded.Category, contentDescription = null) },
                    label = { Text("Tipologie") }
                )
            }
        },
        floatingActionButton = {
            if (selectedTab == 0) {
                ExtendedFloatingActionButton(
                    onClick = {
                        editingItem = null
                        showItemEditor = true
                    },
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text("Aggiungi") }
                )
            } else {
                ExtendedFloatingActionButton(
                    onClick = {
                        editingType = null
                        showTypeEditor = true
                    },
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text("Nuova tipologia") }
                )
            }
        }
    ) { innerPadding ->
        if (selectedTab == 0) {
            DevicesTab(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                linkTypes = snapshot.linkTypes,
                typesById = typesById,
                selectedFilter = selectedFilter,
                items = filteredItems,
                busyIds = busyIds,
                onSelectFilter = { viewModel.setTypeFilter(it) },
                onToggleLight = { item -> viewModel.switchLight(item, desiredOn = null) },
                onTurnOn = { item -> viewModel.switchLight(item, desiredOn = true) },
                onTurnOff = { item -> viewModel.switchLight(item, desiredOn = false) },
                onRefresh = { item -> viewModel.refreshItem(item) },
                onExecuteCustom = { item, action -> viewModel.executeCustomAction(item, action) },
                onPinWidget = { item ->
                    if (PinWidgetHelper.isPinSupported(context)) {
                        val started = PinWidgetHelper.requestPinLightWidget(context, item)
                        if (started) {
                            viewModel.showMessage("Richiesta aggiunta widget per ${item.name} inviata alla Home")
                        } else {
                            viewModel.showMessage("Impossibile creare widget automaticamente. Aggiungilo dalla Home.")
                        }
                    } else {
                        viewModel.showMessage("Il launcher non supporta il pin diretto. Aggiungi il widget dalla schermata Home.")
                    }
                },
                onEdit = { item ->
                    editingItem = item
                    showItemEditor = true
                },
                onDelete = { item -> deletingItem = item },
                onAddFirst = {
                    editingItem = null
                    showItemEditor = true
                },
                onImportJson = { showJsonImport = true }
            )
        } else {
            LinkTypesTab(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                linkTypes = snapshot.linkTypes,
                itemCounts = snapshot.items.groupingBy { it.typeId }.eachCount(),
                onEditType = { type ->
                    editingType = type
                    showTypeEditor = true
                },
                onDeleteType = { type -> deletingType = type }
            )
        }
    }

    if (showItemEditor) {
        ItemEditorDialog(
            initialItem = editingItem,
            linkTypes = snapshot.linkTypes,
            defaultTypeId = selectedFilter ?: DEFAULT_LIGHTS_TYPE_ID,
            onDismiss = { showItemEditor = false },
            onSave = { item ->
                viewModel.saveItem(item)
                showItemEditor = false
            },
            onImportMultiple = { items ->
                viewModel.importItems(items)
                showItemEditor = false
            }
        )
    }

    if (showJsonImport) {
        JsonImportDialog(
            linkTypes = snapshot.linkTypes,
            defaultTypeId = selectedFilter ?: DEFAULT_LIGHTS_TYPE_ID,
            onDismiss = { showJsonImport = false },
            onImportItems = { items ->
                viewModel.importItems(items)
                showJsonImport = false
            }
        )
    }

    if (showTypeEditor) {
        LinkTypeEditorDialog(
            initialType = editingType,
            onDismiss = { showTypeEditor = false },
            onSave = { linkType ->
                viewModel.saveLinkType(linkType)
                showTypeEditor = false
            }
        )
    }

    deletingItem?.let { item ->
        AlertDialog(
            onDismissRequest = { deletingItem = null },
            title = { Text("Elimina ${item.name}?") },
            text = { Text("Il dispositivo e i suoi link salvati verranno rimossi.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteItem(item.id)
                    deletingItem = null
                }) {
                    Text("Elimina", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingItem = null }) {
                    Text("Annulla")
                }
            }
        )
    }

    deletingType?.let { type ->
        AlertDialog(
            onDismissRequest = { deletingType = null },
            title = { Text("Elimina tipologia \"${type.name}\"?") },
            text = { Text("Eventuali dispositivi associati verranno spostati nella tipologia Luci.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteLinkType(type.id)
                    deletingType = null
                }) {
                    Text("Elimina", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingType = null }) {
                    Text("Annulla")
                }
            }
        )
    }
}

@Composable
private fun DevicesTab(
    modifier: Modifier,
    linkTypes: List<LinkType>,
    typesById: Map<String, LinkType>,
    selectedFilter: String?,
    items: List<HttpLinkItem>,
    busyIds: Set<String>,
    onSelectFilter: (String?) -> Unit,
    onToggleLight: (HttpLinkItem) -> Unit,
    onTurnOn: (HttpLinkItem) -> Unit,
    onTurnOff: (HttpLinkItem) -> Unit,
    onRefresh: (HttpLinkItem) -> Unit,
    onExecuteCustom: (HttpLinkItem, CustomHttpAction) -> Unit,
    onPinWidget: (HttpLinkItem) -> Unit,
    onEdit: (HttpLinkItem) -> Unit,
    onDelete: (HttpLinkItem) -> Unit,
    onAddFirst: () -> Unit,
    onImportJson: () -> Unit
) {
    Column(modifier = modifier) {
        // Filter chips by link type
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = selectedFilter == null,
                    onClick = { onSelectFilter(null) },
                    label = { Text("Tutti") }
                )
            }
            items(linkTypes, key = { it.id }) { type ->
                FilterChip(
                    selected = selectedFilter == type.id,
                    onClick = { onSelectFilter(type.id) },
                    leadingIcon = {
                        Icon(
                            imageVector = LinkTypeIcons.resolve(type.iconKey),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    label = { Text(type.name) }
                )
            }
        }

        if (items.isEmpty()) {
            EmptyDevicesState(onAddFirst = onAddFirst, onImportJson = onImportJson)
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(items, key = { it.id }) { item ->
                    val linkType = typesById[item.typeId]
                    val isBusy = item.id in busyIds
                    if (linkType?.behaviorKind == LinkBehaviorKind.CUSTOM_ACTIONS) {
                        CustomActionsDeviceCard(
                            item = item,
                            linkType = linkType,
                            isBusy = isBusy,
                            onExecute = { action -> onExecuteCustom(item, action) },
                            onEdit = { onEdit(item) },
                            onDelete = { onDelete(item) }
                        )
                    } else {
                        LightDeviceCard(
                            item = item,
                            linkType = linkType,
                            isBusy = isBusy,
                            onToggle = { onToggleLight(item) },
                            onTurnOn = { onTurnOn(item) },
                            onTurnOff = { onTurnOff(item) },
                            onRefresh = { onRefresh(item) },
                            onPinWidget = { onPinWidget(item) },
                            onEdit = { onEdit(item) },
                            onDelete = { onDelete(item) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LightDeviceCard(
    item: HttpLinkItem,
    linkType: LinkType?,
    isBusy: Boolean,
    onToggle: () -> Unit,
    onTurnOn: () -> Unit,
    onTurnOff: () -> Unit,
    onRefresh: () -> Unit,
    onPinWidget: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val isOn = item.lastKnownState == LightState.ON
    val isOffline = item.lastKnownState == LightState.OFFLINE
    val accentColor = Color(linkType?.accentColorHex ?: 0xFFFFB300)

    val borderColor by animateColorAsState(
        targetValue = when {
            isOn -> accentColor
            isOffline -> MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
        },
        label = "cardBorder"
    )

    val containerBrush = if (isOn) {
        Brush.linearGradient(
            listOf(
                accentColor.copy(alpha = 0.22f),
                MaterialTheme.colorScheme.surface
            )
        )
    } else {
        Brush.linearGradient(
            listOf(
                MaterialTheme.colorScheme.surface,
                MaterialTheme.colorScheme.surface
            )
        )
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(if (isOn) 1.5.dp else 1.dp, borderColor),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(containerBrush)
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                // Big tactile lightbulb switch button
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(
                            if (isOn) accentColor.copy(alpha = 0.24f)
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .clickable(enabled = !isBusy) { onToggle() },
                    contentAlignment = Alignment.Center
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(26.dp),
                            strokeWidth = 2.5.dp,
                            color = accentColor
                        )
                    } else {
                        Icon(
                            imageVector = LinkTypeIcons.resolve(linkType?.iconKey ?: "lightbulb"),
                            contentDescription = "Commuta luce",
                            tint = if (isOn) AmberBright else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusChip(state = item.lastKnownState, accentColor = accentColor)
                        item.lastUpdatedEpochMs?.let { ts ->
                            Text(
                                text = formatTime(ts),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                IconButton(onClick = onRefresh, enabled = !isBusy) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Leggi stato"
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Modifica"
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Elimina",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Explicit Turn ON / Turn OFF + 1-tap Widget pin
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onTurnOn,
                    enabled = !isBusy && (item.turnOnUrl.isNotBlank() || item.toggleUrl.isNotBlank()),
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isOn) accentColor else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (isOn) Color(0xFF1E1400) else MaterialTheme.colorScheme.onSurface
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lightbulb,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Accendi", fontWeight = FontWeight.SemiBold)
                }

                FilledTonalButton(
                    onClick = onTurnOff,
                    enabled = !isBusy && (item.turnOffUrl.isNotBlank() || item.toggleUrl.isNotBlank()),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PowerSettingsNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Spegni", fontWeight = FontWeight.SemiBold)
                }

                OutlinedButton(
                    onClick = onPinWidget,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Widgets,
                        contentDescription = "Crea widget",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomActionsDeviceCard(
    item: HttpLinkItem,
    linkType: LinkType,
    isBusy: Boolean,
    onExecute: (CustomHttpAction) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val accent = Color(linkType.accentColorHex)
    Card(
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = accent
                        )
                    } else {
                        Icon(
                            imageVector = LinkTypeIcons.resolve(linkType.iconKey),
                            contentDescription = null,
                            tint = accent
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = item.lastStatusMessage ?: linkType.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Modifica")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Elimina")
                }
            }

            if (item.customActions.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item.customActions.forEach { action ->
                        AssistChip(
                            onClick = { if (!isBusy) onExecute(action) },
                            label = { Text(action.label) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = accent
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusChip(state: LightState, accentColor: Color) {
    val (label, bg, fg) = when (state) {
        LightState.ON -> Triple("● ACCESA", accentColor.copy(alpha = 0.22f), AmberBright)
        LightState.OFF -> Triple("○ SPENTA", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
        LightState.OFFLINE -> Triple("OFFLINE", MaterialTheme.colorScheme.error.copy(alpha = 0.2f), MaterialTheme.colorScheme.error)
        LightState.UNKNOWN -> Triple("NON VERIFICATA", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bg
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg
        )
    }
}

@Composable
private fun EmptyDevicesState(
    onAddFirst: () -> Unit,
    onImportJson: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(CircleShape)
                .background(AmberGlow.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Lightbulb,
                contentDescription = null,
                tint = AmberGlow,
                modifier = Modifier.size(44.dp)
            )
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = "Nessuna luce configurata",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Aggiungi i link diretti Supla delle tue luci oppure importa un file JSON per creare subito dispositivi e widget interruttore.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(22.dp))
        Button(
            onClick = onAddFirst,
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Aggiungi prima luce")
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onImportJson,
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Rounded.FileUpload, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Importa file JSON")
        }
    }
}

@Composable
private fun LinkTypesTab(
    modifier: Modifier,
    linkTypes: List<LinkType>,
    itemCounts: Map<String, Int>,
    onEditType: (LinkType) -> Unit,
    onDeleteType: (LinkType) -> Unit
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(linkTypes, key = { it.id }) { type ->
            val accent = Color(type.accentColorHex)
            val count = itemCounts[type.id] ?: 0
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(accent.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = LinkTypeIcons.resolve(type.iconKey),
                            contentDescription = null,
                            tint = accent
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = type.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = buildString {
                                append(
                                    if (type.behaviorKind == LinkBehaviorKind.LIGHT_SWITCH) {
                                        "Interruttore ON/OFF"
                                    } else {
                                        "Azioni HTTP personalizzate"
                                    }
                                )
                                append(" • ")
                                append("$count dispositivi")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { onEditType(type) }) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Modifica tipologia")
                    }
                    if (!type.isBuiltIn) {
                        IconButton(onClick = { onDeleteType(type) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Elimina tipologia")
                        }
                    }
                }
            }
        }
    }
}

private fun formatTime(epochMs: Long): String {
    val formatter = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    return formatter.format(Date(epochMs))
}
