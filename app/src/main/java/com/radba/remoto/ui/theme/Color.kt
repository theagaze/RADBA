package com.radba.remoto.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

data class RadbaExtraColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
)

val LightExtra = RadbaExtraColors(
    success = Color(0xFF2E6B4F),
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFC9EAD9),
    onSuccessContainer = Color(0xFF0E2E20),
    warning = Color(0xFF7A5900),
    onWarning = Color(0xFFFFFFFF),
    warningContainer = Color(0xFFFFDF9E),
    onWarningContainer = Color(0xFF2A1D00),
)

val DarkExtra = RadbaExtraColors(
    success = Color(0xFF8FD3AE),
    onSuccess = Color(0xFF0B2E1D),
    successContainer = Color(0xFF1E4D36),
    onSuccessContainer = Color(0xFFC9EAD9),
    warning = Color(0xFFF5C66B),
    onWarning = Color(0xFF2A1D00),
    warningContainer = Color(0xFF5A4300),
    onWarningContainer = Color(0xFFFFE9B8),
)

val LocalRadbaExtra = staticCompositionLocalOf<RadbaExtraColors> { LightExtra }

val LightColorScheme = lightColorScheme(
    primary = Color(0xFF3569B2),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFBBD6FD),
    onPrimaryContainer = Color(0xFF1B3041),
    secondary = Color(0xFF4F6175),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD7E3F7),
    onSecondaryContainer = Color(0xFF101C2B),
    tertiary = Color(0xFF6B4E8E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE9DDF7),
    onTertiaryContainer = Color(0xFF241533),
    background = Color(0xFFF7F9FF),
    onBackground = Color(0xFF1B3041),
    surface = Color(0xFFF7F9FF),
    onSurface = Color(0xFF1B3041),
    surfaceVariant = Color(0xFFE5E8EF),
    onSurfaceVariant = Color(0xFF44474F),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F4FA),
    surfaceContainer = Color(0xFFEBEEF5),
    surfaceContainerHigh = Color(0xFFE5E8EF),
    surfaceContainerHighest = Color(0xFFDFE2E9),
    outline = Color(0xFF74777F),
    outlineVariant = Color(0xFFC4C6D0),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    scrim = Color(0xFF000000),
)

val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFA8C8FF),
    onPrimary = Color(0xFF0A2E5C),
    primaryContainer = Color(0xFF28497A),
    onPrimaryContainer = Color(0xFFD6E3F7),
    secondary = Color(0xFFBCC7DB),
    onSecondary = Color(0xFF233040),
    secondaryContainer = Color(0xFF38485A),
    onSecondaryContainer = Color(0xFFD6E3F7),
    tertiary = Color(0xFFD7BCF7),
    onTertiary = Color(0xFF3A2A57),
    tertiaryContainer = Color(0xFF513872),
    onTertiaryContainer = Color(0xFFF2E8FF),
    background = Color(0xFF0B0E13),
    onBackground = Color(0xFFE2E6EF),
    surface = Color(0xFF10131A),
    onSurface = Color(0xFFE2E6EF),
    surfaceVariant = Color(0xFF1A1F27),
    onSurfaceVariant = Color(0xFFC4C6D0),
    surfaceContainerLowest = Color(0xFF080A0E),
    surfaceContainerLow = Color(0xFF0E1117),
    surfaceContainer = Color(0xFF12161D),
    surfaceContainerHigh = Color(0xFF1A1F27),
    surfaceContainerHighest = Color(0xFF22272F),
    outline = Color(0xFF8E9199),
    outlineVariant = Color(0xFF3A3E47),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    scrim = Color(0xFF000000),
)
