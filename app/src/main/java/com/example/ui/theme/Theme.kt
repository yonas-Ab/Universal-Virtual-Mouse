package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ObsidianColorScheme =
  darkColorScheme(
    primary = ElectricCyan,
    onPrimary = ObsidianBg,
    primaryContainer = DeepTeal,
    onPrimaryContainer = ElectricCyan,
    secondary = EmeraldActive,
    onSecondary = ObsidianBg,
    secondaryContainer = SlateSurfaceHigh,
    onSecondaryContainer = TextPrimary,
    tertiary = AmberWarning,
    onTertiary = ObsidianBg,
    error = CrimsonStop,
    onError = TextPrimary,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = SlateSurface,
    onSurface = TextPrimary,
    surfaceVariant = SlateSurfaceHigh,
    onSurfaceVariant = TextSecondary,
    outline = SlateBorder,
  )

private val AppShapes =
  Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
  )

@Composable
fun VirtualMouseTheme(
  content: @Composable () -> Unit,
) {
  MaterialTheme(
    colorScheme = ObsidianColorScheme,
    typography = AppTypography,
    shapes = AppShapes,
    content = content,
  )
}
