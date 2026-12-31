package com.shelfie.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LightColors =
    lightColorScheme(
        primary = TerracottaPrimary,
        onPrimary = TerracottaOnPrimary,
        primaryContainer = TerracottaContainer,
        onPrimaryContainer = TerracottaOnContainer,
        secondary = ForestSecondary,
        onSecondary = ForestOnSecondary,
        secondaryContainer = ForestContainer,
        onSecondaryContainer = ForestOnContainer,
        tertiary = AmberTertiary,
        onTertiary = AmberOnTertiary,
        tertiaryContainer = AmberContainer,
        onTertiaryContainer = AmberOnContainer,
        background = ParchmentBackground,
        onBackground = ParchmentOnBackground,
        surface = ParchmentSurface,
        onSurface = ParchmentOnBackground,
        surfaceVariant = ParchmentSurfaceVariant,
        onSurfaceVariant = ParchmentOnSurfaceVariant,
        outline = ParchmentOutline
    )

private val DarkColors =
    darkColorScheme(
        primary = DarkTerracottaPrimary,
        onPrimary = DarkTerracottaOnPrimary,
        primaryContainer = DarkTerracottaContainer,
        onPrimaryContainer = DarkTerracottaOnContainer,
        secondary = DarkForestSecondary,
        onSecondary = DarkForestOnSecondary,
        secondaryContainer = DarkForestContainer,
        onSecondaryContainer = DarkForestOnContainer,
        tertiary = DarkAmberTertiary,
        onTertiary = DarkAmberOnTertiary,
        tertiaryContainer = DarkAmberContainer,
        onTertiaryContainer = DarkAmberOnContainer,
        background = WalnutBackground,
        onBackground = WalnutOnBackground,
        surface = WalnutSurface,
        onSurface = WalnutOnBackground,
        surfaceVariant = WalnutSurfaceVariant,
        onSurfaceVariant = WalnutOnSurfaceVariant,
        outline = WalnutOutline
    )

@Composable
fun ShelfieTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = ShelfieTypography,
        content = content
    )
}
