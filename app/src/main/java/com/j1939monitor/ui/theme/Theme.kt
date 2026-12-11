package com.j1939monitor.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object Palette {
    val Bg = Color(0xFF0F1419)
    val Surface = Color(0xFF161C24)
    val Divider = Color(0xFF263040)
    val Accent = Color(0xFF4FC3F7)
    val Amber = Color(0xFFF5B041)
    val Red = Color(0xFFEF5350)
    val Green = Color(0xFF66BB6A)
    val Text = Color(0xFFE6EDF3)
    val TextDim = Color(0xFF9AA7B4)
}

private val scheme = darkColorScheme(
    primary = Palette.Accent,
    onPrimary = Palette.Bg,
    background = Palette.Bg,
    onBackground = Palette.Text,
    surface = Palette.Surface,
    onSurface = Palette.Text,
    surfaceVariant = Palette.Surface,
    onSurfaceVariant = Palette.TextDim,
    surfaceContainer = Palette.Surface,
    outline = Palette.Divider,
    outlineVariant = Palette.Divider,
    error = Palette.Red,
)

@Composable
fun J1939Theme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, content = content)
}
