package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val FourMindDarkColorScheme = darkColorScheme(
    primary = AgentChiefCyan,
    onPrimary = Color(0xFF001F26),
    primaryContainer = AgentChiefSoft,
    onPrimaryContainer = Color(0xFFCFFAFE),
    secondary = AgentEditorViolet,
    onSecondary = Color(0xFF1F0A42),
    secondaryContainer = AgentEditorSoft,
    onSecondaryContainer = Color(0xFFEDE9FE),
    tertiary = AgentFacebookBlue,
    onTertiary = Color(0xFF061B44),
    tertiaryContainer = AgentFacebookSoft,
    onTertiaryContainer = Color(0xFFDBEAFE),
    background = ObsidianVoid,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianVoid,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianElevated,
    surfaceContainerHigh = ObsidianCard,
    surfaceContainerHighest = Color(0xFF212A3C),
    outline = ObsidianBorder,
    outlineVariant = Color(0xFF1B2230),
    error = StatusDanger,
    onError = Color(0xFF2B0000),
    errorContainer = Color(0xFF450A0A),
    onErrorContainer = Color(0xFFFEE2E2)
)

val FourMindShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun FourMindTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FourMindDarkColorScheme,
        typography = Typography,
        shapes = FourMindShapes,
        content = content
    )
}
