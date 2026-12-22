package de.lau5er.whatsthere.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

// Follows the system light/dark setting. No dynamic (wallpaper) colors: they clashed with the brand colors.
private fun AppColors.toScheme(dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = turquoise,
        onPrimary = onTurquoise,
        primaryContainer = turquoiseLight,
        onPrimaryContainer = textDark,
        secondary = turquoiseDark,
        onSecondary = if (dark) onTurquoise else surface,
        secondaryContainer = turquoiseLight,
        onSecondaryContainer = textDark,
        tertiary = turquoiseDark,
        background = background,
        onBackground = textDark,
        surface = surface,
        onSurface = textDark,
        surfaceVariant = turquoiseLight,
        onSurfaceVariant = textMedium,
        surfaceContainerLowest = surface,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surface,
        surfaceContainerHighest = surface,
        outline = textLight,
        outlineVariant = textLight,
        error = warning
    )
}

@Composable
fun WhatsThereTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (darkTheme) DarkAppColors else LightAppColors
    CompositionLocalProvider(LocalAppColors provides colors) {
        MaterialTheme(colorScheme = colors.toScheme(darkTheme), typography = Typography, content = content)
    }
}
