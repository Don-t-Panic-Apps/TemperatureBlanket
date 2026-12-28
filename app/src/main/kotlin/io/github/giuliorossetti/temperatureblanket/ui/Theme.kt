package io.github.giuliorossetti.temperatureblanket.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val light = lightColorScheme(
    primary = Color(0xFF2C5599),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8E4F7),
    onPrimaryContainer = Color(0xFF0E2A55),
    secondary = Color(0xFF50617A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDBE3EF),
    onSecondaryContainer = Color(0xFF1C2A3D),
    tertiary = Color(0xFFA23B22),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFBDFC9),
    onTertiaryContainer = Color(0xFF4A1808),
    background = Color(0xFFF7F9FC),
    onBackground = Color(0xFF19202B),
    surface = Color(0xFFF7F9FC),
    onSurface = Color(0xFF19202B),
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF465364),
    surfaceContainerLow = Color(0xFFF0F3F8),
    surfaceContainer = Color(0xFFEAEFF5),
    surfaceContainerHigh = Color(0xFFE4EAF2),
    outline = Color(0xFF758396),
    outlineVariant = Color(0xFFC4CDD9),
)

private val dark = darkColorScheme(
    primary = Color(0xFFA9C6F5),
    onPrimary = Color(0xFF0E2A55),
    primaryContainer = Color(0xFF27477D),
    onPrimaryContainer = Color(0xFFD8E4F7),
    secondary = Color(0xFFB8C7DB),
    onSecondary = Color(0xFF223248),
    secondaryContainer = Color(0xFF37475E),
    onSecondaryContainer = Color(0xFFDBE3EF),
    tertiary = Color(0xFFFFB597),
    onTertiary = Color(0xFF5B1D0B),
    tertiaryContainer = Color(0xFF7A2C17),
    onTertiaryContainer = Color(0xFFFBDFC9),
    background = Color(0xFF11161E),
    onBackground = Color(0xFFE2E8F0),
    surface = Color(0xFF11161E),
    onSurface = Color(0xFFE2E8F0),
    surfaceVariant = Color(0xFF3A4555),
    onSurfaceVariant = Color(0xFFBDC8D6),
    surfaceContainerLow = Color(0xFF181E28),
    surfaceContainer = Color(0xFF1D2430),
    surfaceContainerHigh = Color(0xFF27303D),
    outline = Color(0xFF8391A4),
    outlineVariant = Color(0xFF3A4555),
)

@Composable
fun BlanketTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) dark else light, content = content)
}
