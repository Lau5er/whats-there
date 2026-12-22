package de.lau5er.whatsthere.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// App colors for light and dark mode. All text/background pairs reach WCAG AA (4.5:1).
data class AppColors(
    val turquoise: Color,       // top bars, primary buttons; also used as text on surfaces
    val onTurquoise: Color,     // text and icons on turquoise
    val turquoiseDark: Color,   // accent text on backgrounds
    val turquoiseLight: Color,  // tinted chips and badges
    val background: Color,
    val surface: Color,
    val textDark: Color,
    val textMedium: Color,
    val textLight: Color,       // borders, disabled controls
    val warning: Color          // expired / expiring soon
)

val LightAppColors = AppColors(
    turquoise = Color(0xFF008577),
    onTurquoise = Color(0xFFFFFFFF),
    turquoiseDark = Color(0xFF00695E),
    turquoiseLight = Color(0xFFC8F2EC),
    background = Color(0xFFF5F7F7),
    surface = Color(0xFFFFFFFF),
    textDark = Color(0xFF1A1C1C),
    textMedium = Color(0xFF5B6261),
    textLight = Color(0xFF858C8B),
    warning = Color(0xFFC62828)
)

val DarkAppColors = AppColors(
    turquoise = Color(0xFF4DD0C4),
    onTurquoise = Color(0xFF00201E),
    turquoiseDark = Color(0xFF80E6DB),
    turquoiseLight = Color(0xFF004D45),
    background = Color(0xFF121414),
    surface = Color(0xFF1C2120),
    textDark = Color(0xFFE0E3E2),
    textMedium = Color(0xFFBEC9C7),
    textLight = Color(0xFF899391),
    warning = Color(0xFFFF8A80)
)

val LocalAppColors = staticCompositionLocalOf { LightAppColors }

// Read like constants, resolve to the current mode.
val Turquoise: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.turquoise
val OnTurquoise: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.onTurquoise
val TurquoiseDark: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.turquoiseDark
val TurquoiseLight: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.turquoiseLight
val BackgroundLight: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.background
val SurfaceWhite: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.surface
val TextDark: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.textDark
val TextMedium: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.textMedium
val TextLight: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.textLight
val LidlRed: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.warning
