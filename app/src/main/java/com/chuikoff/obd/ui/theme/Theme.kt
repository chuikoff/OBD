package com.chuikoff.obd.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** OLED Cockpit («Приборка») design tokens used across Readings, Fuel History and shared chrome. */
object CockpitColors {
    val Bg = Color(0xFF050608)
    val NavBg = Color(0xFF080A0E)
    val NavBorder = Color(0xFF171C24)
    val Card = Color(0xFF0B0E13)
    val CardElevated = Color(0xFF11161F)
    val Border = Color(0xFF1B212B)
    val BorderStrong = Color(0xFF2C3340)
    val Track = Color(0xFF1A212B)
    val TextPrimary = Color(0xFFF2F4F8)
    val TextSecondary = Color(0xFF9AA3B5)
    val TextMuted = Color(0xFF7D8595)

    val Emerald = Color(0xFF3DDC84)
    val EmeraldBg = Color(0xFF0E2A1D)
    val EmeraldBorder = Color(0xFF1F5A3B)
    val IceBlue = Color(0xFF4AA3FF)
    val Amber = Color(0xFFFFB020)
    val Orange = Color(0xFFFF8A2B)
    val Red = Color(0xFFFF5A5A)
    val RedBg = Color(0xFF2A1215)
    val RedBorder = Color(0xFF5A2026)
}

private val CockpitDarkScheme = darkColorScheme(
    primary = CockpitColors.Emerald,
    onPrimary = Color(0xFF041A0E),
    primaryContainer = CockpitColors.EmeraldBg,
    onPrimaryContainer = CockpitColors.Emerald,
    secondary = CockpitColors.IceBlue,
    onSecondary = Color(0xFF041526),
    secondaryContainer = Color(0xFF10202E),
    onSecondaryContainer = CockpitColors.IceBlue,
    tertiary = CockpitColors.Amber,
    onTertiary = Color(0xFF241600),
    background = CockpitColors.Bg,
    onBackground = CockpitColors.TextPrimary,
    surface = CockpitColors.Bg,
    onSurface = CockpitColors.TextPrimary,
    surfaceVariant = CockpitColors.CardElevated,
    onSurfaceVariant = CockpitColors.TextSecondary,
    outline = CockpitColors.BorderStrong,
    outlineVariant = CockpitColors.Border,
    error = CockpitColors.Red,
    onError = Color(0xFF2B0507),
    errorContainer = CockpitColors.RedBg,
    onErrorContainer = Color(0xFFFFB4B4)
)

@Composable
fun ObdTheme(content: @Composable () -> Unit) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            @Suppress("DEPRECATION")
            window.statusBarColor = CockpitColors.Bg.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = CockpitColors.NavBg.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
    }
    MaterialTheme(
        colorScheme = CockpitDarkScheme,
        content = content
    )
}
