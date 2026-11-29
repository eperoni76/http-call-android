package com.httpcall.lights.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.DoorFront
import androidx.compose.material.icons.rounded.Garage
import androidx.compose.material.icons.rounded.Http
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.ui.graphics.vector.ImageVector

data class IconChoice(
    val key: String,
    val label: String,
    val icon: ImageVector
)

object LinkTypeIcons {
    val choices: List<IconChoice> = listOf(
        IconChoice("lightbulb", "Lampadina", Icons.Rounded.Lightbulb),
        IconChoice("power", "Presa / Interruttore", Icons.Rounded.PowerSettingsNew),
        IconChoice("garage", "Garage / Cancello", Icons.Rounded.Garage),
        IconChoice("door", "Porta", Icons.Rounded.DoorFront),
        IconChoice("lock", "Serratura", Icons.Rounded.Lock),
        IconChoice("thermostat", "Clima / Caldaia", Icons.Rounded.Thermostat),
        IconChoice("fan", "Ventola / AC", Icons.Rounded.AcUnit),
        IconChoice("bell", "Allarme / Avviso", Icons.Rounded.NotificationsActive),
        IconChoice("link", "HTTP Generico", Icons.Rounded.Http)
    )

    val accentColors: List<Long> = listOf(
        0xFFFFB300, // Warm Amber
        0xFF42A5F5, // Sky Blue
        0xFF66BB6A, // Emerald
        0xFFAB47BC, // Violet
        0xFFEF5350, // Coral Red
        0xFF26A69A  // Teal
    )

    fun resolve(key: String): ImageVector =
        choices.firstOrNull { it.key == key }?.icon ?: Icons.Rounded.Http
}
