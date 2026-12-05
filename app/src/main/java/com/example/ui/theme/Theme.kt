package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.model.ThemeMode

private val QuickPdfLightColors = lightColorScheme(
  primary = CrimsonPrimaryLight,
  onPrimary = OnCrimsonLight,
  primaryContainer = CrimsonContainerLight,
  onPrimaryContainer = OnCrimsonContainerLight,
  secondary = SlateSecondaryLight,
  onSecondary = OnSlateLight,
  secondaryContainer = SlateContainerLight,
  onSecondaryContainer = OnSlateContainerLight,
  tertiary = ShieldTertiaryLight,
  onTertiary = OnShieldLight,
  tertiaryContainer = ShieldContainerLight,
  onTertiaryContainer = OnShieldContainerLight,
  background = PaperBackgroundLight,
  onBackground = InkOnSurfaceLight,
  surface = PaperSurfaceLight,
  onSurface = InkOnSurfaceLight,
  surfaceVariant = PaperSurfaceVariantLight,
  onSurfaceVariant = InkOnSurfaceVariantLight,
  surfaceContainer = PaperSurfaceContainerLight,
  outline = HairlineOutlineLight,
)

private val QuickPdfDarkColors = darkColorScheme(
  primary = CrimsonPrimaryDark,
  onPrimary = OnCrimsonDark,
  primaryContainer = CrimsonContainerDark,
  onPrimaryContainer = OnCrimsonContainerDark,
  secondary = SlateSecondaryDark,
  onSecondary = OnSlateDark,
  secondaryContainer = SlateContainerDark,
  onSecondaryContainer = OnSlateContainerDark,
  tertiary = ShieldTertiaryDark,
  onTertiary = OnShieldDark,
  tertiaryContainer = ShieldContainerDark,
  onTertiaryContainer = OnShieldContainerDark,
  background = InkBackgroundDark,
  onBackground = PaperOnSurfaceDark,
  surface = InkSurfaceDark,
  onSurface = PaperOnSurfaceDark,
  surfaceVariant = InkSurfaceVariantDark,
  onSurfaceVariant = PaperOnSurfaceVariantDark,
  surfaceContainer = InkSurfaceContainerDark,
  outline = HairlineOutlineDark,
)

val QuickPdfShapes = Shapes(
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(22.dp),
  extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun QuickPdfTheme(
  themeMode: ThemeMode = ThemeMode.SYSTEM,
  dynamicColor: Boolean = true,
  content: @Composable () -> Unit,
) {
  val isDark = when (themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
  }

  val colorScheme = when {
    dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
      val context = LocalContext.current
      if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    isDark -> QuickPdfDarkColors
    else -> QuickPdfLightColors
  }

  MaterialTheme(
    colorScheme = colorScheme,
    typography = QuickPdfTypography,
    shapes = QuickPdfShapes,
    content = content,
  )
}
