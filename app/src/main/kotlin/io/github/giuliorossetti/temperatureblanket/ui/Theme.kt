package io.github.giuliorossetti.temperatureblanket.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import io.github.giuliorossetti.temperatureblanket.R

// Lana non tinta, mora e mirtillo: tinte che non compaiono nella scala delle temperature,
// così l'interfaccia non si confonde con i colori della coperta.
private val light = lightColorScheme(
    primary = Color(0xFF7A2F63),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF3DAEA),
    onPrimaryContainer = Color(0xFF4A1239),
    secondary = Color(0xFF6B5A75),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE5D3E2),
    onSecondaryContainer = Color(0xFF33213D),
    tertiary = Color(0xFF3F6B57),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD3E8DC),
    onTertiaryContainer = Color(0xFF123626),
    background = Color(0xFFF3F1F6),
    onBackground = Color(0xFF33213D),
    surface = Color(0xFFF3F1F6),
    onSurface = Color(0xFF33213D),
    surfaceVariant = Color(0xFFE0D9E6),
    onSurfaceVariant = Color(0xFF655470),
    surfaceContainerLow = Color(0xFFFBFAFC),
    surfaceContainer = Color(0xFFE9E4EE),
    surfaceContainerHigh = Color(0xFFE4DEEA),
    outline = Color(0xFF8A7A95),
    outlineVariant = Color(0xFFCBC0D3),
)

private val dark = darkColorScheme(
    primary = Color(0xFFF0A9D6),
    onPrimary = Color(0xFF4A1239),
    primaryContainer = Color(0xFF62264F),
    onPrimaryContainer = Color(0xFFF9DDEE),
    secondary = Color(0xFFCDBBD8),
    onSecondary = Color(0xFF35263F),
    secondaryContainer = Color(0xFF4F3C5B),
    onSecondaryContainer = Color(0xFFEEDFF5),
    tertiary = Color(0xFFA6CFB9),
    onTertiary = Color(0xFF123626),
    tertiaryContainer = Color(0xFF2B4F3E),
    onTertiaryContainer = Color(0xFFD3E8DC),
    background = Color(0xFF211829),
    onBackground = Color(0xFFEDE6F2),
    surface = Color(0xFF211829),
    onSurface = Color(0xFFEDE6F2),
    surfaceVariant = Color(0xFF45374F),
    onSurfaceVariant = Color(0xFFCBBCD6),
    surfaceContainerLow = Color(0xFF281E31),
    surfaceContainer = Color(0xFF30253A),
    surfaceContainerHigh = Color(0xFF3A2E45),
    outline = Color(0xFF9A89A6),
    outlineVariant = Color(0xFF54445F),
)

private val lettering = FontFamily(Font(R.font.grandstander_700, FontWeight.Bold))
private val body = FontFamily(
    Font(R.font.nunito_400, FontWeight.Normal),
    Font(R.font.nunito_600, FontWeight.SemiBold),
    Font(R.font.nunito_700, FontWeight.Bold),
)

private val typography = Typography().run {
    fun TextStyle.title() = copy(fontFamily = lettering, fontWeight = FontWeight.Bold)
    fun TextStyle.text(weight: FontWeight = FontWeight.Normal) = copy(fontFamily = body, fontWeight = weight)
    Typography(
        displayLarge = displayLarge.title(), displayMedium = displayMedium.title(), displaySmall = displaySmall.title(),
        headlineLarge = headlineLarge.title(), headlineMedium = headlineMedium.title(), headlineSmall = headlineSmall.title(),
        titleLarge = titleLarge.title(), titleMedium = titleMedium.title(), titleSmall = titleSmall.text(FontWeight.Bold),
        bodyLarge = bodyLarge.text(), bodyMedium = bodyMedium.text(), bodySmall = bodySmall.text(),
        labelLarge = labelLarge.text(FontWeight.Bold), labelMedium = labelMedium.text(FontWeight.SemiBold),
        labelSmall = labelSmall.text(FontWeight.Bold),
    )
}

@Composable
fun BlanketTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) dark else light, typography = typography, content = content)
}
