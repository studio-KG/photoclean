package com.photoclean.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

@Composable
fun PhotoCleanTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) DarkPalette else LightPalette

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.accent,
            onPrimaryContainer = palette.onAccent,
            secondary = palette.accent2,
            onSecondary = palette.onAccent,
            background = palette.bg,
            onBackground = palette.ink,
            surface = palette.card,
            onSurface = palette.ink,
            surfaceVariant = palette.card2,
            onSurfaceVariant = palette.ink2,
            outline = palette.line,
            error = palette.danger,
            onError = palette.onAccent,
            errorContainer = palette.dangerSoft,
            onErrorContainer = palette.danger
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.accent,
            onPrimaryContainer = palette.onAccent,
            secondary = palette.accent2,
            onSecondary = palette.onAccent,
            background = palette.bg,
            onBackground = palette.ink,
            surface = palette.card,
            onSurface = palette.ink,
            surfaceVariant = palette.card2,
            onSurfaceVariant = palette.ink2,
            outline = palette.line,
            error = palette.danger,
            onError = palette.onAccent,
            errorContainer = palette.dangerSoft,
            onErrorContainer = palette.danger
        )
    }

    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = PhotoTypography,
            content = content
        )
    }
}
