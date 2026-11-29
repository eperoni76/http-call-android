package com.httpcall.lights.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.httpcall.lights.data.model.LinkBehaviorKind
import com.httpcall.lights.data.model.LinkType
import com.httpcall.lights.ui.LinkTypeIcons
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LinkTypeEditorDialog(
    initialType: LinkType?,
    onDismiss: () -> Unit,
    onSave: (LinkType) -> Unit
) {
    val isEditing = initialType != null
    var name by remember { mutableStateOf(initialType?.name.orEmpty()) }
    var iconKey by remember { mutableStateOf(initialType?.iconKey ?: "lightbulb") }
    var behaviorKind by remember {
        mutableStateOf(initialType?.behaviorKind ?: LinkBehaviorKind.CUSTOM_ACTIONS)
    }
    var accentColorHex by remember {
        mutableLongStateOf(initialType?.accentColorHex ?: LinkTypeIcons.accentColors.first())
    }
    var error by remember { mutableStateOf<String?>(null) }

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
                    text = if (isEditing) "Modifica tipologia" else "Nuova tipologia di link",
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
                            error = null
                        },
                        label = { Text("Nome tipologia (es. Cancelli, Prese, Clima)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = "Modalità chiamate",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = behaviorKind == LinkBehaviorKind.LIGHT_SWITCH,
                            onClick = { behaviorKind = LinkBehaviorKind.LIGHT_SWITCH },
                            label = { Text("Interruttore ON/OFF (read/on/off/toggle)") }
                        )
                        FilterChip(
                            selected = behaviorKind == LinkBehaviorKind.CUSTOM_ACTIONS,
                            onClick = { behaviorKind = LinkBehaviorKind.CUSTOM_ACTIONS },
                            label = { Text("Azioni HTTP personalizzate") }
                        )
                    }

                    Text(
                        text = "Icona",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LinkTypeIcons.choices.forEach { choice ->
                            val selected = choice.key == iconKey
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (selected) Color(accentColorHex).copy(alpha = 0.25f)
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    )
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) Color(accentColorHex) else Color.Transparent,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable { iconKey = choice.key },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = choice.icon,
                                    contentDescription = choice.label,
                                    tint = if (selected) Color(accentColorHex)
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Text(
                        text = "Colore accento",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LinkTypeIcons.accentColors.forEach { hex ->
                            val selected = hex == accentColorHex
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(hex))
                                    .border(
                                        width = if (selected) 3.dp else 0.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                        shape = CircleShape
                                    )
                                    .clickable { accentColorHex = hex }
                            )
                        }
                    }

                    error?.let { msg ->
                        Text(
                            text = msg,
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
                            val trimmed = name.trim()
                            if (trimmed.isBlank()) {
                                error = "Inserisci un nome per la tipologia."
                                return@Button
                            }
                            onSave(
                                LinkType(
                                    id = initialType?.id ?: UUID.randomUUID().toString(),
                                    name = trimmed,
                                    iconKey = iconKey,
                                    behaviorKind = behaviorKind,
                                    accentColorHex = accentColorHex,
                                    isBuiltIn = initialType?.isBuiltIn ?: false
                                )
                            )
                        }
                    ) {
                        Text("Salva")
                    }
                }
            }
        }
    }
}
