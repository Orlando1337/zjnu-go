package edu.zjnu.campus.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

val LocalCampusPalette = staticCompositionLocalOf { AppleFluidLightPalette }

object CampusTheme {
  val palette: CampusPalette
    @Composable
    get() = LocalCampusPalette.current
}

private val FluidDarkColorScheme = darkColorScheme(
  primary = AppleFluidDarkPalette.accent,
  onPrimary = AppleFluidDarkPalette.accentOn,
  primaryContainer = AppleFluidDarkPalette.surface2,
  onPrimaryContainer = AppleFluidDarkPalette.ink,
  secondary = AppleFluidDarkPalette.accent,
  onSecondary = AppleFluidDarkPalette.accentOn,
  background = AppleFluidDarkPalette.bg,
  onBackground = AppleFluidDarkPalette.ink,
  surface = AppleFluidDarkPalette.surface,
  onSurface = AppleFluidDarkPalette.ink,
  surfaceVariant = AppleFluidDarkPalette.surface2,
  onSurfaceVariant = AppleFluidDarkPalette.muted,
  outline = AppleFluidDarkPalette.hairlineStrong,
  error = AppleFluidDarkPalette.danger,
  errorContainer = AppleFluidDarkPalette.dangerSoft,
  onErrorContainer = AppleFluidDarkPalette.danger,
)

private val FluidLightColorScheme = lightColorScheme(
  primary = AppleFluidLightPalette.accent,
  onPrimary = AppleFluidLightPalette.accentOn,
  primaryContainer = AppleFluidLightPalette.surface2,
  onPrimaryContainer = AppleFluidLightPalette.ink,
  secondary = AppleFluidLightPalette.accent,
  onSecondary = AppleFluidLightPalette.accentOn,
  background = AppleFluidLightPalette.bg,
  onBackground = AppleFluidLightPalette.ink,
  surface = AppleFluidLightPalette.surface,
  onSurface = AppleFluidLightPalette.ink,
  surfaceVariant = AppleFluidLightPalette.surface2,
  onSurfaceVariant = AppleFluidLightPalette.muted,
  outline = AppleFluidLightPalette.hairlineStrong,
  error = AppleFluidLightPalette.danger,
  errorContainer = AppleFluidLightPalette.dangerSoft,
  onErrorContainer = AppleFluidLightPalette.danger,
)

@Composable
fun ZJNUCampusTheme(
  themeMode: ThemeMode = ThemeMode.SYSTEM,
  content: @Composable () -> Unit,
) {
  val systemDark = isSystemInDarkTheme()
  val useDark = when (themeMode) {
    ThemeMode.SYSTEM -> systemDark
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
  }
  val palette = if (useDark) AppleFluidDarkPalette else AppleFluidLightPalette
  val colorScheme = if (useDark) FluidDarkColorScheme else FluidLightColorScheme

  val view = LocalView.current
  if (!view.isInEditMode) {
    SideEffect {
      val window = (view.context as? Activity)?.window ?: return@SideEffect
      val controller = WindowCompat.getInsetsController(window, view)
      controller.isAppearanceLightStatusBars = !useDark
      controller.isAppearanceLightNavigationBars = !useDark
    }
  }

  CompositionLocalProvider(LocalCampusPalette provides palette) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = CampusTypography,
      content = content,
    )
  }
}
