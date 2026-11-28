package com.example.memorybridge.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

/**
 * One fixed, light MemoryKaki scheme. No wallpaper-based dynamic colour and no automatic dark
 * mode: older users get the same familiar, high-contrast app every time (dark theme is
 * deliberately unsupported, see docs/UX_ISSUES_AND_PRIORITIES.md P2).
 */
private val MemoryKakiColorScheme = lightColorScheme(
    primary = Teal,
    onPrimary = Card,
    primaryContainer = TealContainer,
    onPrimaryContainer = OnTealContainer,
    secondary = TealDark,
    onSecondary = Card,
    secondaryContainer = TealContainer,
    onSecondaryContainer = OnTealContainer,
    tertiary = Gold,
    onTertiary = Ink,
    tertiaryContainer = GoldContainer,
    onTertiaryContainer = OnGoldContainer,
    error = Coral,
    onError = Card,
    errorContainer = CoralContainer,
    onErrorContainer = Ink,
    background = Cream,
    onBackground = Ink,
    surface = Cream,
    onSurface = Ink,
    surfaceVariant = CreamDeep,
    onSurfaceVariant = InkSoft,
    surfaceTint = Teal,
    outline = Line,
    outlineVariant = LineSoft,
    surfaceBright = Card,
    surfaceContainerLowest = Card,
    surfaceContainerLow = Card,
    surfaceContainer = Card,
    surfaceContainerHigh = Card,
    surfaceContainerHighest = CreamDeep
)

private val MemoryKakiShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun MemoryBridgeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MemoryKakiColorScheme,
        typography = Typography,
        shapes = MemoryKakiShapes,
        content = content
    )
}
