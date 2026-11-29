package com.httpcall.lights.ui.dialogs

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.httpcall.lights.data.JsonImportParseResult
import com.httpcall.lights.data.JsonLinkImporter
import com.httpcall.lights.data.SuplaUrlHelper
import com.httpcall.lights.data.model.CustomHttpAction
import com.httpcall.lights.data.model.DEFAULT_LIGHTS_TYPE_ID
import com.httpcall.lights.data.model.HttpLinkItem
import com.httpcall.lights.data.model.HttpMethod
import com.httpcall.lights.data.model.LinkBehaviorKind
import com.httpcall.lights.data.model.LinkType
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemEditorDialog(
    initialItem: HttpLinkItem?,
    linkTypes: List<LinkType>,
    defaultTypeId: String = DEFAULT_LIGHTS_TYPE_ID,
    onDismiss: () -> Unit,
    onSave: (HttpLinkItem) -> Unit,
    onImportMultiple: ((List<HttpLinkItem>) -> Unit)? = null
) {
    val context = LocalContext.current
    val isEditing = initialItem != null
    var name by remember { mutableStateOf(initialItem?.name.orEmpty()) }
    var selectedTypeId by remember {
        mutableStateOf(
            initialItem?.typeId
                ?: linkTypes.firstOrNull { it.id == defaultTypeId }?.id
                ?: linkTypes.firstOrNull()?.id
                ?: DEFAULT_LIGHTS_TYPE_ID
        )
    }
    var httpMethod by remember { mutableStateOf(initialItem?.httpMethod ?: HttpMethod.GET) }

    // Light switch URLs
    var suplaQuickInput by remember { mutableStateOf("") }
    var readUrl by remember { mutableStateOf(initialItem?.readUrl.orEmpty()) }
    var turnOnUrl by remember { mutableStateOf(initialItem?.turnOnUrl.orEmpty()) }
    var turnOffUrl by remember { mutableStateOf(initialItem?.turnOffUrl.orEmpty()) }
    var toggleUrl by remember { mutableStateOf(initialItem?.toggleUrl.orEmpty()) }
    var quickFillFeedback by remember { mutableStateOf<String?>(null) }
    var pendingBulkImport by remember { mutableStateOf<List<HttpLinkItem>?>(null) }

    val jsonFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val content = context.contentResolver.openInputStream(uri)
                    ?.bufferedReader()
                    ?.use { it.readText() }
                    .orEmpty()
                when (val parsed = JsonLinkImporter.parse(content)) {
                    is JsonImportParseResult.Success -> {
                        if (parsed.drafts.size == 1) {
                            val draft = parsed.drafts.first()
                            if (name.isBlank() && !draft.name.isNullOrBlank()) {
                                name = draft.name
                            }
                            if (draft.readUrl.isNotBlank()) readUrl = draft.readUrl
                            if (draft.turnOnUrl.isNotBlank()) turnOnUrl = draft.turnOnUrl
                            if (draft.turnOffUrl.isNotBlank()) turnOffUrl = draft.turnOffUrl
                            if (draft.toggleUrl.isNotBlank()) toggleUrl = draft.toggleUrl
                            pendingBulkImport = null
                            quickFillFeedback = "Link caricati dal file JSON (${draft.configuredLinksCount} voci)."
                        } else {
                            pendingBulkImport = parsed.drafts.mapIndexed { idx, draft ->
                                draft.toHttpLinkItem(
                                    fallbackName = "Luce ${idx + 1}",
                                    typeId = selectedTypeId,
                                    httpMethod = httpMethod
                                )
                            }
                            quickFillFeedback = "Trovati ${parsed.drafts.size} dispositivi nel file JSON."
                        }
                    }
                    is JsonImportParseResult.Error -> {
                        pendingBulkImport = null
                        quickFillFeedback = parsed.message
                    }
                }
            } catch (e: Exception) {
                pendingBulkImport = null
                quickFillFeedback = "Errore apertura file JSON: ${e.localizedMessage ?: "non leggibile"}"
            }
        }
    }

    // Custom actions for generic link types
    val customActions = remember {
        mutableStateListOf<CustomHttpAction>().apply {
            if (initialItem != null && initialItem.customActions.isNotEmpty()) {
                addAll(initialItem.customActions)
            } else {
                add(CustomHttpAction(label = "Esegui", url = ""))
            }
        }
    }

    val selectedType = linkTypes.firstOrNull { it.id == selectedTypeId }
    val behaviorKind = selectedType?.behaviorKind ?: LinkBehaviorKind.LIGHT_SWITCH

    var validationError by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Text(
                    text = if (isEditing) "Modifica dispositivo" else "Nuovo dispositivo",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(14.dp))

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            name = it
                            validationError = null
                        },
                        label = { Text("Nome (es. Comodino Sara)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Tipologia selector
                    Text(
                        text = "Tipologia",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        linkTypes.forEach { type ->
                            FilterChip(
                                selected = type.id == selectedTypeId,
                                onClick = { selectedTypeId = type.id },
                                label = { Text(type.name) }
                            )
                        }
                    }

                    // HTTP Method selector
                    Text(
                        text = "Metodo HTTP",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        HttpMethod.entries.forEach { method ->
                            FilterChip(
                                selected = httpMethod == method,
                                onClick = { httpMethod = method },
                                label = { Text(method.name) }
                            )
                        }
                    }

                    HorizontalDivider()

                    if (behaviorKind == LinkBehaviorKind.LIGHT_SWITCH) {
                        // Supla quick-fill helper
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Auto-compila link Supla",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Incolla un qualsiasi link diretto Supla (es. .../read) per generare automaticamente read, turn-on, turn-off e toggle.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedTextField(
                                    value = suplaQuickInput,
                                    onValueChange = {
                                        suplaQuickInput = it
                                        quickFillFeedback = null
                                    },
                                    placeholder = { Text("https://svr133.supla.org/direct/.../read") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            jsonFileLauncher.launch(
                                                arrayOf("application/json", "text/plain", "*/*")
                                            )
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.FileOpen,
                                            contentDescription = null
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("File JSON")
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            val derived = SuplaUrlHelper.deriveLightLinks(suplaQuickInput)
                                            if (derived != null) {
                                                readUrl = derived.readUrl
                                                turnOnUrl = derived.turnOnUrl
                                                turnOffUrl = derived.turnOffUrl
                                                toggleUrl = derived.toggleUrl
                                                pendingBulkImport = null
                                                quickFillFeedback = "Tutti i 4 link Supla compilati!"
                                                validationError = null
                                            } else {
                                                quickFillFeedback = "Inserisci un URL valido che inizi con http:// o https://"
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.AutoFixHigh,
                                            contentDescription = null
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Auto Supla")
                                    }
                                }
                                quickFillFeedback?.let { msg ->
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                pendingBulkImport?.let { bulkList ->
                                    if (onImportMultiple != null) {
                                        Button(
                                            onClick = { onImportMultiple(bulkList) },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Importa tutti (${bulkList.size} dispositivi)")
                                        }
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = readUrl,
                            onValueChange = { readUrl = it },
                            label = { Text("Link Read (lettura stato)") },
                            placeholder = { Text("https://.../read") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = turnOnUrl,
                            onValueChange = { turnOnUrl = it },
                            label = { Text("Link Turn On (accendi)") },
                            placeholder = { Text("https://.../turn-on") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = turnOffUrl,
                            onValueChange = { turnOffUrl = it },
                            label = { Text("Link Turn Off (spegni)") },
                            placeholder = { Text("https://.../turn-off") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = toggleUrl,
                            onValueChange = { toggleUrl = it },
                            label = { Text("Link Toggle (commuta)") },
                            placeholder = { Text("https://.../toggle") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        // Custom actions list
                        Text(
                            text = "Azioni HTTP personalizzate",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        customActions.forEachIndexed { index, action ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        OutlinedTextField(
                                            value = action.label,
                                            onValueChange = { newLabel ->
                                                customActions[index] = action.copy(label = newLabel)
                                            },
                                            label = { Text("Etichetta azione") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (customActions.size > 1) {
                                            IconButton(onClick = { customActions.removeAt(index) }) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Delete,
                                                    contentDescription = "Rimuovi azione"
                                                )
                                            }
                                        }
                                    }
                                    OutlinedTextField(
                                        value = action.url,
                                        onValueChange = { newUrl ->
                                            customActions[index] = action.copy(url = newUrl, method = httpMethod)
                                        },
                                        label = { Text("URL chiamata HTTP") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                customActions.add(
                                    CustomHttpAction(
                                        label = "Azione ${customActions.size + 1}",
                                        url = "",
                                        method = httpMethod
                                    )
                                )
                            }
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Aggiungi azione")
                        }
                    }

                    validationError?.let { error ->
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Annulla")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val trimmedName = name.trim()
                            if (trimmedName.isBlank()) {
                                validationError = "Inserisci un nome per il dispositivo."
                                return@Button
                            }

                            if (behaviorKind == LinkBehaviorKind.LIGHT_SWITCH) {
                                val hasAny = listOf(readUrl, turnOnUrl, turnOffUrl, toggleUrl)
                                    .any { it.trim().isNotBlank() }
                                if (!hasAny) {
                                    validationError = "Inserisci almeno un link HTTP."
                                    return@Button
                                }
                                val item = HttpLinkItem(
                                    id = initialItem?.id ?: UUID.randomUUID().toString(),
                                    name = trimmedName,
                                    typeId = selectedTypeId,
                                    httpMethod = httpMethod,
                                    readUrl = readUrl.trim(),
                                    turnOnUrl = turnOnUrl.trim(),
                                    turnOffUrl = turnOffUrl.trim(),
                                    toggleUrl = toggleUrl.trim(),
                                    lastKnownState = initialItem?.lastKnownState
                                        ?: com.httpcall.lights.data.model.LightState.UNKNOWN,
                                    lastStatusMessage = initialItem?.lastStatusMessage,
                                    lastUpdatedEpochMs = initialItem?.lastUpdatedEpochMs
                                )
                                onSave(item)
                            } else {
                                val validActions = customActions
                                    .map { it.copy(label = it.label.trim(), url = it.url.trim(), method = httpMethod) }
                                    .filter { it.label.isNotBlank() && it.url.isNotBlank() }
                                if (validActions.isEmpty()) {
                                    validationError = "Configura almeno un'azione con etichetta e URL."
                                    return@Button
                                }
                                val item = HttpLinkItem(
                                    id = initialItem?.id ?: UUID.randomUUID().toString(),
                                    name = trimmedName,
                                    typeId = selectedTypeId,
                                    httpMethod = httpMethod,
                                    customActions = validActions,
                                    lastKnownState = initialItem?.lastKnownState
                                        ?: com.httpcall.lights.data.model.LightState.UNKNOWN,
                                    lastStatusMessage = initialItem?.lastStatusMessage,
                                    lastUpdatedEpochMs = initialItem?.lastUpdatedEpochMs
                                )
                                onSave(item)
                            }
                        }
                    ) {
                        Text("Salva")
                    }
                }
            }
        }
    }
}
