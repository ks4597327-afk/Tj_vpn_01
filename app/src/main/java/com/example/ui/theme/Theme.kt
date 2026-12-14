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

private val TjDarkColorScheme =
  darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = DeepBlack,
    primaryContainer = EmeraldMuted,
    onPrimaryContainer = EmeraldBright,
    secondary = TealInfo,
    onSecondary = DeepBlack,
    secondaryContainer = ObsidianElevated,
    onSecondaryContainer = CrispWhite,
    tertiary = EmeraldBright,
    onTertiary = DeepBlack,
    background = DeepBlack,
    onBackground = CrispWhite,
    surface = ObsidianSurface,
    onSurface = CrispWhite,
    surfaceVariant = ObsidianElevated,
    onSurfaceVariant = MistGray,
    outline = ObsidianBorder,
    outlineVariant = SlateDim,
    error = CoralAlert,
    onError = CrispWhite,
  )

private val TjLightColorScheme =
  lightColorScheme(
    primary = EmeraldDeep,
    onPrimary = LightSurface,
    primaryContainer = LightSurfaceElevated,
    onPrimaryContainer = EmeraldDeep,
    secondary = TealInfo,
    onSecondary = LightSurface,
    secondaryContainer = LightSurfaceElevated,
    onSecondaryContainer = ForestInk,
    tertiary = EmeraldPrimary,
    onTertiary = LightSurface,
    background = LightCanvas,
    onBackground = ForestInk,
    surface = LightSurface,
    onSurface = ForestInk,
    surfaceVariant = LightSurfaceElevated,
    onSurfaceVariant = ForestSecondaryInk,
    outline = LightBorder,
    outlineVariant = MistGray,
    error = CoralAlert,
    onError = LightSurface,
  )

@Composable
fun TjVpnTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  dynamicColor: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme =
    when {
      dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
      }
      darkTheme -> TjDarkColorScheme
      else -> TjLightColorScheme
    }

  MaterialTheme(
    colorScheme = colorScheme,
    typography = TjVpnTypography,
    shapes = TjVpnShapes,
    content = content,
  )
}
