package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val UltronDarkScheme = darkColorScheme(
  primary = UltronCrimson,
  onPrimary = UltronCoreWhite,
  primaryContainer = UltronCrimsonDeep,
  onPrimaryContainer = UltronCoreWhite,
  secondary = UltronRose,
  onSecondary = ObsidianBlack,
  tertiary = UltronMagenta,
  background = ObsidianBlack,
  onBackground = TextPrimary,
  surface = ObsidianSurface,
  onSurface = TextPrimary,
  surfaceVariant = CosmicViolet,
  onSurfaceVariant = TextSecondary,
  outline = HairlineDivider
)

@Composable
fun UltronTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = UltronDarkScheme,
    typography = UltronTypography,
    content = content
  )
}
