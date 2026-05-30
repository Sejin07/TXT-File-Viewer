package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

private val ElegantColorScheme = darkColorScheme(
  primary = ElegantPrimary,
  onPrimary = ElegantOnPrimary,
  primaryContainer = ElegantPrimaryContainer,
  onPrimaryContainer = ElegantOnPrimaryContainer,
  secondary = ElegantSecondary,
  secondaryContainer = ElegantSecondaryContainer,
  onSecondaryContainer = ElegantOnSecondaryContainer,
  background = ElegantBackground,
  onBackground = ElegantOnBackground,
  surface = ElegantSurface,
  onSurface = ElegantOnSurface,
  surfaceVariant = ElegantSurface,
  onSurfaceVariant = ElegantOnSurface,
  outline = ElegantOutline
)

private val DarkColorScheme = ElegantColorScheme

private val LightColorScheme = ElegantColorScheme

@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = true,
  // Disable dynamic color so Elegant Dark is applied perfectly
  dynamicColor: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme = ElegantColorScheme

  MaterialTheme(colorScheme = colorScheme, typography = Typography, content = content)
}
