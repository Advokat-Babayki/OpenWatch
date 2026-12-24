package com.openwatch.app.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val FallbackDarkColors = darkColorScheme(
    primary = Color(0xFF7DD3FC),
    onPrimary = Color(0xFF04212E),
    primaryContainer = Color(0xFF12384A),
    onPrimaryContainer = Color(0xFFC8ECFF),
    secondary = Color(0xFFA7F3D0),
    onSecondary = Color(0xFF052E23),
    secondaryContainer = Color(0xFF123B30),
    onSecondaryContainer = Color(0xFFC9F7E3),
    tertiary = Color(0xFFFCD34D),
    onTertiary = Color(0xFF2A2100),
    background = Color(0xFF0B0F14),
    onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF111820),
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = Color(0xFF1A2430),
    onSurfaceVariant = Color(0xFFA9B7C6),
    outline = Color(0xFF33414F),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF3B0907),
)

private val FallbackLightColors = lightColorScheme(
    primary = Color(0xFF00658A),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFC4E7FF),
    onPrimaryContainer = Color(0xFF001E2C),
    secondary = Color(0xFF006B5B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFF9CF2DD),
    onSecondaryContainer = Color(0xFF00201A),
    tertiary = Color(0xFF7A5900),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDEA6),
    onTertiaryContainer = Color(0xFF271900),
    background = Color(0xFFF6FAFE),
    onBackground = Color(0xFF171C20),
    surface = Color(0xFFF6FAFE),
    onSurface = Color(0xFF171C20),
    surfaceVariant = Color(0xFFDCE4EA),
    onSurfaceVariant = Color(0xFF40484D),
    outline = Color(0xFF70787E),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
)

private val OpenWatchShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Material You: wallpaper-derived dynamic colors on Android 12+, fixed fallback below. */
@Composable
fun OpenWatchTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> FallbackDarkColors
        else -> FallbackLightColors
    }
    MaterialTheme(
        colorScheme = colors,
        shapes = OpenWatchShapes,
        content = content,
    )
}
