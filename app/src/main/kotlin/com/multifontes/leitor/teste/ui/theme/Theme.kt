package com.multifontes.leitor.teste.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.multifontes.leitor.teste.ui.settings.Accent
import com.multifontes.leitor.teste.ui.theme.Accent as AccentColor

/** Cor primária de cada destaque dos Ajustes. */
fun accentColor(accent: Accent): Color = when (accent) {
    Accent.TEAL -> Primary
    Accent.VIOLET -> Secondary
    Accent.PINK -> Color(0xFFEC4899)
    Accent.AMBER -> AccentColor
}

/** Cor do texto/ícone sobre a cor de destaque (âmbar precisa de texto escuro). */
fun accentOnColor(accent: Accent): Color =
    if (accent == Accent.AMBER) Color(0xFF1A1A1A) else OnPrimary

private fun darkScheme(accent: Accent = Accent.TEAL) = darkColorScheme(
    primary = accentColor(accent),
    onPrimary = accentOnColor(accent),
    primaryContainer = accentColor(accent).copy(alpha = 0.6f),
    secondary = Secondary,
    onSecondary = OnPrimary,
    tertiary = AccentColor,
    background = Background,
    onBackground = OnBackground,
    surface = Surface,
    onSurface = OnSurface,
    surfaceVariant = SurfaceVariant,
    onSurfaceVariant = OnSurfaceMuted,
    error = Error,
    outline = Divider
)

private fun pureBlackScheme(accent: Accent = Accent.TEAL) = darkScheme(accent).copy(
    background = Color.Black,
    surface = Color(0xFF0A0A0A),
    surfaceVariant = Color(0xFF141414)
)

private fun lightScheme(accent: Accent = Accent.TEAL) = lightColorScheme(
    primary = accentColor(accent),
    onPrimary = accentOnColor(accent),
    primaryContainer = accentColor(accent).copy(alpha = 0.6f),
    secondary = Secondary,
    onSecondary = OnPrimary,
    tertiary = AccentColor,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceMuted,
    error = LightError,
    outline = LightDivider
)

/**
 * Tema do app teste. A onda de Ajustes liga isto às preferências
 * guardadas (modo sistema/escuro/claro, preto absoluto, destaque);
 * por omissão segue o sistema, com teal como destaque.
 */
@Composable
fun TesteTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    pureBlack: Boolean = false,
    accent: Accent = Accent.TEAL,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        darkTheme && pureBlack -> pureBlackScheme(accent)
        darkTheme -> darkScheme(accent)
        else -> lightScheme(accent)
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        content = content
    )
}
