package com.ateef.omnibot.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val OmniBotDarkColorScheme =
  darkColorScheme(
    primary = CyanPrimary,
    onPrimary = CyanOnPrimary,
    primaryContainer = CyanContainer,
    onPrimaryContainer = CyanPrimary,
    secondary = AmberGold,
    onSecondary = AmberOnSecondary,
    tertiary = EmeraldActive,
    onTertiary = EmeraldOnActive,
    error = CrimsonDanger,
    onError = TextPrimary,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = SlateSurface,
    onSurface = TextPrimary,
    surfaceVariant = SlateContainer,
    onSurfaceVariant = TextSecondary,
    outline = SlateBorder,
  )

@Composable
fun OmniBotTheme(content: @Composable () -> Unit) {
  MaterialTheme(colorScheme = OmniBotDarkColorScheme, typography = Typography, content = content)
}
