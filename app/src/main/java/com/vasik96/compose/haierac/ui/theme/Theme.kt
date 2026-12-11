package com.vasik96.compose.haierac.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.vasik96.compose.haierac.data.ThemeMode

// Cool "fresh air" palette used when wallpaper colors are turned off.
private val LightColors = lightColorScheme(
    primary = Color(0xFF2B6385),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFC8E6FF),
    onPrimaryContainer = Color(0xFF064B6C),
    secondary = Color(0xFF4F616E),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD2E5F5),
    onSecondaryContainer = Color(0xFF374955),
    tertiary = Color(0xFF8E4D30),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDBCD),
    onTertiaryContainer = Color(0xFF71361B),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF93000A),
    background = Color(0xFFF7F9FF),
    onBackground = Color(0xFF181C20),
    surface = Color(0xFFF7F9FF),
    onSurface = Color(0xFF181C20),
    surfaceVariant = Color(0xFFDDE3EA),
    onSurfaceVariant = Color(0xFF41474D),
    outline = Color(0xFF71787E),
    outlineVariant = Color(0xFFC1C7CE),
    surfaceBright = Color(0xFFF7F9FF),
    surfaceDim = Color(0xFFD7DADF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F4F9),
    surfaceContainer = Color(0xFFEBEEF3),
    surfaceContainerHigh = Color(0xFFE6E8EE),
    surfaceContainerHighest = Color(0xFFE0E3E8),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF97CDF3),
    onPrimary = Color(0xFF00344D),
    primaryContainer = Color(0xFF064B6C),
    onPrimaryContainer = Color(0xFFC8E6FF),
    secondary = Color(0xFFB6C9D8),
    onSecondary = Color(0xFF21323E),
    secondaryContainer = Color(0xFF374955),
    onSecondaryContainer = Color(0xFFD2E5F5),
    tertiary = Color(0xFFFFB596),
    onTertiary = Color(0xFF552007),
    tertiaryContainer = Color(0xFF71361B),
    onTertiaryContainer = Color(0xFFFFDBCD),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF101418),
    onBackground = Color(0xFFE0E3E8),
    surface = Color(0xFF101418),
    onSurface = Color(0xFFE0E3E8),
    surfaceVariant = Color(0xFF41474D),
    onSurfaceVariant = Color(0xFFC1C7CE),
    outline = Color(0xFF8B9198),
    outlineVariant = Color(0xFF41474D),
    surfaceBright = Color(0xFF353A3E),
    surfaceDim = Color(0xFF101418),
    surfaceContainerLowest = Color(0xFF0A0F13),
    surfaceContainerLow = Color(0xFF181C20),
    surfaceContainer = Color(0xFF1C2024),
    surfaceContainerHigh = Color(0xFF262A2F),
    surfaceContainerHighest = Color(0xFF31353A),
)

@Composable
fun ThemeMode.isDark(): Boolean = when (this) {
    ThemeMode.System -> isSystemInDarkTheme()
    ThemeMode.Light -> false
    ThemeMode.Dark -> true
}

/** Material 3 Expressive theme with expressive motion. */
@Composable
fun HaierACTheme(
    themeMode: ThemeMode = ThemeMode.System,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val dark = themeMode.isDark()
    val context = LocalContext.current
    // minSdk 35: dynamic color is always available.
    val colorScheme = when {
        dynamicColor && dark -> dynamicDarkColorScheme(context)
        dynamicColor -> dynamicLightColorScheme(context)
        dark -> DarkColors
        else -> LightColors
    }
    CompositionLocalProvider(LocalDarkTheme provides dark) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            typography = Typography,
            content = content,
        )
    }
}

val LocalDarkTheme = staticCompositionLocalOf { false }

/**
 * Surfaces like the system Settings app: list items are always lighter than what they sit on
 * in dark theme (screen, dialog or sheet).
 */
object AppSurfaces {
    /** Screen background. */
    val background: Color
        @Composable get() = with(MaterialTheme.colorScheme) {
            if (LocalDarkTheme.current) surface else surfaceContainer
        }

    /** List items and cards on [background]. */
    val item: Color
        @Composable get() = with(MaterialTheme.colorScheme) {
            if (LocalDarkTheme.current) surfaceContainerHigh else surfaceBright
        }

    /** List items inside dialogs. */
    val itemOnDialog: Color
        @Composable get() = with(MaterialTheme.colorScheme) {
            if (LocalDarkTheme.current) surfaceBright else surfaceContainerLowest
        }

    /** Dialog container. */
    val dialog: Color
        @Composable get() = MaterialTheme.colorScheme.surfaceContainer
}
