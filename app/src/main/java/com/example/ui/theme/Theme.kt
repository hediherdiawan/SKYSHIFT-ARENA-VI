package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val SkyshiftDarkScheme = darkColorScheme(
    primary = CyanElectric,
    onPrimary = DeepSpaceNavy,
    primaryContainer = TacticalSlate,
    onPrimaryContainer = CyanSoft,
    secondary = AmberAlert,
    onSecondary = DeepSpaceNavy,
    tertiary = EmeraldShield,
    error = CrimsonDanger,
    background = DeepSpaceNavy,
    onBackground = TextPrimary,
    surface = TacticalSlate,
    onSurface = TextPrimary,
    surfaceVariant = PanelGlass,
    onSurfaceVariant = TextSecondary,
    outline = PanelBorder
)

private val SkyshiftShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp)
)

@Composable
fun SkyshiftArenaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SkyshiftDarkScheme,
        typography = SkyshiftTypography,
        shapes = SkyshiftShapes,
        content = content
    )
}
