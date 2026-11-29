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
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.httpcall.lights.data.ImportedLightDraft
import com.httpcall.lights.data.JsonImportParseResult
import com.httpcall.lights.data.JsonLinkImporter
import com.httpcall.lights.data.model.DEFAULT_LIGHTS_TYPE_ID
import com.httpcall.lights.data.model.HttpLinkItem
import com.httpcall.lights.data.model.LinkType

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JsonImportDialog(
    linkTypes: List<LinkType>,
    defaultTypeId: String = DEFAULT_LIGHTS_TYPE_ID,
    onDismiss: () -> Unit,
    onImportItems: (List<HttpLinkItem>) -> Unit
) {
    val context = LocalContext.current
    var selectedTypeId by remember {
        mutableStateOf(
            linkTypes.firstOrNull { it.id == defaultTypeId }?.id
                ?: linkTypes.firstOrNull()?.id
                ?: DEFAULT_LIGHTS_TYPE_ID
        )
    }
    var jsonText by remember { mutableStateOf("") }
    var fileStatus by remember { mutableStateOf<String?>(null) }
    var showExample by remember { mutableStateOf(false) }

    val parseResult = remember(jsonText) {
        if (jsonText.isBlank()) null else JsonLinkImporter.parse(jsonText)
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val content = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                if (!content.isNullOrBlank()) {
                    jsonText = content
                    fileStatus = "File JSON caricato con successo."
                } else {
                    fileStatus = "Il file selezionato è vuoto."
                }
            } catch (e: Exception) {
                fileStatus = "Errore lettura file: ${e.localizedMessage ?: "impossibile aprire"}"
            }
        }
    }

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
                    text = "Importa da JSON",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Seleziona un file .json o incolla il JSON con uno o più oggetti (read, turn-on, turn-off, toggle).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(14.dp))

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Tipologia di destinazione",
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                openDocumentLauncher.launch(
                                    arrayOf("application/json", "text/plain", "*/*")
                                )
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.FileOpen, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Scegli file .json")
                        }

                        OutlinedButton(
                            onClick = { showExample = !showExample }
                        ) {
                            Icon(Icons.Rounded.Code, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Esempio")
                        }
                    }

                    fileStatus?.let { status ->
                        Text(
                            text = status,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    if (showExample) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "Formato supportato (array, mappa o oggetto singolo):",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = JsonLinkImporter.exampleJson,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                TextButton(onClick = {
                                    jsonText = JsonLinkImporter.exampleJson
                                    showExample = false
                                }) {
                                    Text("Usa questo esempio")
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = jsonText,
                        onValueChange = {
                            jsonText = it
                            fileStatus = null
                        },
                        label = { Text("Contenuto JSON") },
                        placeholder = { Text("{ \"Comodino Sara\": { \"read\": \"...\", \"turn-on\": \"...\" } }") },
                        minLines = 5,
                        maxLines = 10,
                        modifier = Modifier.fillMaxWidth()
                    )

                    when (parseResult) {
                        is JsonImportParseResult.Success -> {
                            PreviewImportedDrafts(drafts = parseResult.drafts)
                        }
                        is JsonImportParseResult.Error -> {
                            Text(
                                text = parseResult.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        null -> Unit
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
                    val validDrafts = (parseResult as? JsonImportParseResult.Success)?.drafts
                    Button(
                        enabled = !validDrafts.isNullOrEmpty(),
                        onClick = {
                            val items = validDrafts.orEmpty().mapIndexed { index, draft ->
                                draft.toHttpLinkItem(
                                    fallbackName = "Luce ${index + 1}",
                                    typeId = selectedTypeId
                                )
                            }
                            onImportItems(items)
                        }
                    ) {
                        val count = validDrafts?.size ?: 0
                        Text(if (count > 0) "Importa ($count)" else "Importa")
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewImportedDrafts(drafts: List<ImportedLightDraft>) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Pronti all'importazione: ${drafts.size} dispositivi",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            drafts.take(6).forEachIndexed { idx, draft ->
                val displayName = draft.name ?: "Luce ${idx + 1}"
                Text(
                    text = "• $displayName (${draft.configuredLinksCount} link)",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (drafts.size > 6) {
                Text(
                    text = "... e altri ${drafts.size - 6}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
