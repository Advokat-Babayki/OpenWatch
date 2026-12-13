package com.openwatch.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val OpenWatchColors = darkColorScheme(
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

private val OpenWatchShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun OpenWatchTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = OpenWatchColors,
        shapes = OpenWatchShapes,
        content = content,
    )
}
