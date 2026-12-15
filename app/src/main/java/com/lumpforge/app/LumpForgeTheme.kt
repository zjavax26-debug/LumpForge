package com.lumpforge.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun LumpForgeTheme(
    mode: String,
    content: @Composable () -> Unit
) {
    val useDark = when (mode) {
        "light" -> false
        "system" -> isSystemInDarkTheme()
        else -> true
    }
    val palette = if (useDark) {
        darkColorScheme(
            primary = Color(0xFFB4A7F5),
            onPrimary = Color(0xFF171329),
            secondary = Color(0xFF90CCC5),
            onSecondary = Color(0xFF10201E),
            background = Color(0xFF080F14),
            onBackground = Color(0xFFE4E9EE),
            surface = Color(0xFF0D161D),
            onSurface = Color(0xFFE4E9EE),
            surfaceVariant = Color(0xFF202B34),
            onSurfaceVariant = Color(0xFFABB7C1),
            secondaryContainer = Color(0xFF263A43),
            onSecondaryContainer = Color(0xFFE3EEF2),
            outline = Color(0xFF65747F),
            error = Color(0xFFFFB4AB)
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF6750A4),
            onPrimary = Color.White,
            secondary = Color(0xFF386A65),
            onSecondary = Color.White,
            background = Color(0xFFFFF9FF),
            onBackground = Color(0xFF1C1B1F),
            surface = Color(0xFFFFF9FF),
            onSurface = Color(0xFF1C1B1F),
            surfaceVariant = Color(0xFFE8E0EC),
            onSurfaceVariant = Color(0xFF49454F),
            secondaryContainer = Color(0xFFE8DEF8),
            onSecondaryContainer = Color(0xFF1D192B),
            outline = Color(0xFF79747E)
        )
    }
    MaterialTheme(colorScheme = palette, content = content)
}
