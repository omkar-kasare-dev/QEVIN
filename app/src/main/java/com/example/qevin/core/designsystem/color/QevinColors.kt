package com.example.qevin.core.designsystem.color

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

@Immutable
data class QevinPalette(
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val elevatedSurface: Color,
    val primary: Color,
    val primaryDark: Color,
    val lavender: Color,
    val purpleGlow: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textDisabled: Color,
    val onAccent: Color,
    val divider: Color,
    val outline: Color,
    val success: Color,
    val error: Color,
    val warning: Color,
    val info: Color,
    val sentMessage: Color,
    val receivedMessage: Color,
    val overlay: Color
)

val QevinDarkPalette = QevinPalette(
    background = Color(0xFF05031B),
    surface = Color(0xFF100B2B),
    surfaceVariant = Color(0xFF191336),
    elevatedSurface = Color(0xFF211A40),
    primary = Color(0xFF8B35FF),
    primaryDark = Color(0xFF5415D8),
    lavender = Color(0xFFD9B9FF),
    purpleGlow = Color(0xFFB477FF),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFAAA4C5),
    textDisabled = Color(0xFF69627F),
    onAccent = Color(0xFFFFFFFF),
    divider = Color(0xFF292344),
    outline = Color(0xFF494064),
    success = Color(0xFF42D69B),
    error = Color(0xFFFF5C75),
    warning = Color(0xFFFFC66D),
    info = Color(0xFF72B7FF),
    sentMessage = Color(0xFF6323C9),
    receivedMessage = Color(0xFF191336),
    overlay = Color(0x9905031B)
)


val QevinLightPalette = QevinPalette(
    background = Color(0xFFF7F5FC),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFEEEAF8),
    elevatedSurface = Color(0xFFFFFFFF),
    primary = Color(0xFF7A22F0),
    primaryDark = Color(0xFF5415D8),
    lavender = Color(0xFF6B2BC9),
    purpleGlow = Color(0xFF8B35FF),
    textPrimary = Color(0xFF16112E),
    textSecondary = Color(0xFF5A5475),
    textDisabled = Color(0xFF9C96B3),
    onAccent = Color(0xFFFFFFFF),
    divider = Color(0xFFE3DFF0),
    outline = Color(0xFFC4BDDB),
    success = Color(0xFF137A52),
    error = Color(0xFFC62843),
    warning = Color(0xFF8A5A00),
    info = Color(0xFF1565C0),
    sentMessage = Color(0xFF6323C9),
    receivedMessage = Color(0xFFEEEAF8),
    overlay = Color(0x6616112E)
)

object QevinColors {

    /** Compose state, so screens redraw when the palette changes. */
    var palette: QevinPalette by mutableStateOf(QevinDarkPalette)
        internal set

    val Background: Color get() = palette.background
    val Surface: Color get() = palette.surface
    val SurfaceVariant: Color get() = palette.surfaceVariant
    val ElevatedSurface: Color get() = palette.elevatedSurface

    val Primary: Color get() = palette.primary
    val PrimaryDark: Color get() = palette.primaryDark
    val Lavender: Color get() = palette.lavender
    val PurpleGlow: Color get() = palette.purpleGlow

    val TextPrimary: Color get() = palette.textPrimary
    val TextSecondary: Color get() = palette.textSecondary
    val TextDisabled: Color get() = palette.textDisabled

    /** Text and icons on purple or red fills. */
    val OnAccent: Color get() = palette.onAccent

    val Divider: Color get() = palette.divider
    val Outline: Color get() = palette.outline

    val Success: Color get() = palette.success
    val Error: Color get() = palette.error
    val Warning: Color get() = palette.warning
    val Info: Color get() = palette.info

    val SentMessage: Color get() = palette.sentMessage
    val ReceivedMessage: Color get() = palette.receivedMessage

    val Overlay: Color get() = palette.overlay
}