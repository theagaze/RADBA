package com.radba.remoto.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

@Composable
fun RadbaTheme(content: @Composable () -> Unit) {
    val darkTheme = isSystemInDarkTheme()
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extraColors = if (darkTheme) DarkExtra else LightExtra
    CompositionLocalProvider(LocalRadbaExtra provides extraColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = RadbaTypography,
            shapes = RadbaShapes,
            content = content,
        )
    }
}
