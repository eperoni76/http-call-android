package com.httpcall.lights.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val AmberGlow = Color(0xFFFFB300)
val AmberBright = Color(0xFFFFD54F)
val SlateDarkBg = Color(0xFF0E131B)
val SlateDarkSurface = Color(0xFF171E2B)
val SlateDarkSurfaceVariant = Color(0xFF20293A)

private val DarkColors = darkColorScheme(
    primary = AmberGlow,
    onPrimary = Color(0xFF1E1400),
    primaryContainer = Color(0xFF473100),
    onPrimaryContainer = Color(0xFFFFE082),
    secondary = Color(0xFF64B5F6),
    onSecondary = Color(0xFF00243D),
    background = SlateDarkBg,
    onBackground = Color(0xFFF1F5F9),
    surface = SlateDarkSurface,
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = SlateDarkSurfaceVariant,
    onSurfaceVariant = Color(0xFF9AA6BC),
    outline = Color(0xFF334155),
    error = Color(0xFFEF9A9A),
    onError = Color(0xFF3F0B0B)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFFD98A00),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFEBB8),
    onPrimaryContainer = Color(0xFF3D2700),
    secondary = Color(0xFF1E6FB8),
    onSecondary = Color.White,
    background = Color(0xFFF6F7FA),
    onBackground = Color(0xFF131923),
    surface = Color.White,
    onSurface = Color(0xFF131923),
    surfaceVariant = Color(0xFFE9EEF5),
    onSurfaceVariant = Color(0xFF515E73),
    outline = Color(0xFFCBD5E1),
    error = Color(0xFFC62828),
    onError = Color.White
)

@Composable
fun HttpCallLightsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
