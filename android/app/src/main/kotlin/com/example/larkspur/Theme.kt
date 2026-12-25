package com.example.larkspur

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Pine = Color(0xFF2F5D4A)
val Mist = Color(0xFFE8EDE8)
val Sand = Color(0xFFFDF1D8)

private val Colors = lightColorScheme(
    primary = Pine, onPrimary = Color.White, secondaryContainer = Mist, onSecondaryContainer = Pine,
    background = Color(0xFFF6F4EE), onBackground = Color(0xFF1D2A24),
    surface = Color.White, onSurface = Color(0xFF1D2A24), onSurfaceVariant = Color(0xFF5D6B64),
    outline = Color(0xFFAEBAB3), outlineVariant = Color(0xFFDFE5E0),
    error = Color(0xFFB3261E), errorContainer = Color(0xFFFBE3E1), onErrorContainer = Color(0xFF8C1D18),
)

@Composable
fun LarkspurTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = Colors, content = content)
