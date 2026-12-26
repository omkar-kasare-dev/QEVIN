package com.example.qevin.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.example.qevin.core.designsystem.color.QevinColors
import com.example.qevin.core.designsystem.color.QevinDarkPalette
import com.example.qevin.core.designsystem.color.QevinLightPalette
import com.example.qevin.core.designsystem.shape.QevinShapes
import com.example.qevin.core.designsystem.typography.QevinTypography
import com.example.qevin.domain.model.ThemeMode

@Composable
fun isQevinDark(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
}

@Composable
fun QEVINTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val dark = isQevinDark(themeMode)
    val palette = if (dark) QevinDarkPalette else QevinLightPalette

    // Set before any screen below reads it.
    remember(palette) { QevinColors.palette = palette }

    val colorScheme = remember(palette) {
        val base = if (dark) darkColorScheme() else lightColorScheme()
        base.copy(
            primary = palette.primary,
            onPrimary = palette.onAccent,
            primaryContainer = palette.primaryDark,
            onPrimaryContainer = palette.onAccent,
            secondary = palette.lavender,
            onSecondary = palette.background,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceVariant,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.outline,
            outlineVariant = palette.divider,
            error = palette.error,
            onError = palette.onAccent
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = QevinTypography,
        shapes = QevinShapes,
        content = content
    )
}