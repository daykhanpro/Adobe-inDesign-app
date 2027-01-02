package com.partsez.kitapchy.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Ink = Color(0xFF14213D)
val Paper = Color(0xFFFBFBF8)
val Amber = Color(0xFFFFB000)
val Covers = listOf(Color(0xFFA8324A), Color(0xFF1F7A6D), Color(0xFF3B4CC0), Color(0xFF6B3FA0))

@Composable
fun KitapTheme(night: Boolean, content: @Composable () -> Unit) {
    val colors = if (night) darkColorScheme(
        primary = Color(0xFFAFC3FF), onPrimary = Ink,
        background = Color(0xFF101318), surface = Color(0xFF101318)
    ) else lightColorScheme(
        primary = Ink, onPrimary = Color.White,
        background = Paper, surface = Paper, onBackground = Ink, onSurface = Ink
    )
    MaterialTheme(colorScheme = colors) { Surface(content = content) }
}
