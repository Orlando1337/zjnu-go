package edu.zjnu.campus.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
  primary = ZjnuGreen,
  onPrimary = Color.White,
  primaryContainer = ZjnuGreenLight,
  onPrimaryContainer = ZjnuGreenDark,
  secondary = ZjnuTealAccent,
  onSecondary = Color.White,
  background = ZjnuSurface,
  onBackground = Color(0xFF0F172A),
  surface = ZjnuCard,
  onSurface = Color(0xFF0F172A),
  surfaceVariant = Color(0xFFF1F5F9),
  onSurfaceVariant = Color(0xFF475569),
  outline = ZjnuOutline,
)

private val DarkColors = darkColorScheme(
  primary = Color(0xFF2DD4BF),
  onPrimary = Color(0xFF042F2E),
  primaryContainer = Color(0xFF115E59),
  onPrimaryContainer = Color(0xFFCCFBF1),
  secondary = Color(0xFF38BDF8),
  background = Color(0xFF0F172A),
  onBackground = Color(0xFFF8FAFC),
  surface = Color(0xFF1E293B),
  onSurface = Color(0xFFF8FAFC),
  surfaceVariant = Color(0xFF334155),
  onSurfaceVariant = Color(0xFFCBD5E1),
)

@Composable
fun ZJNUCampusTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  MaterialTheme(
    colorScheme = if (darkTheme) DarkColors else LightColors,
    typography = Typography,
    content = content,
  )
}
