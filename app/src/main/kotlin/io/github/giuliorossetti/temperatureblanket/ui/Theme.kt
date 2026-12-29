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

// Cipria, latte e lampone: una stanza calda che lascia parlare i colori della coperta.
private val light = lightColorScheme(
    primary = Color(0xFFB24A6C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF9DCE3),
    onPrimaryContainer = Color(0xFF5A1C33),
    secondary = Color(0xFF7F5F6D),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF6DDE2),
    onSecondaryContainer = Color(0xFF4A2C3A),
    tertiary = Color(0xFF5F7A5C),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDDEAD6),
    onTertiaryContainer = Color(0xFF2C4229),
    background = Color(0xFFFBF0F1),
    onBackground = Color(0xFF4A2C3A),
    surface = Color(0xFFFBF0F1),
    onSurface = Color(0xFF4A2C3A),
    surfaceVariant = Color(0xFFF0DCE0),
    onSurfaceVariant = Color(0xFF7A5A68),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFBFA),
    surfaceContainer = Color(0xFFFFF7F6),
    surfaceContainerHigh = Color(0xFFFFF7F6),
    surfaceContainerHighest = Color(0xFFF6E6E8),
    outline = Color(0xFFB08A98),
    outlineVariant = Color(0xFFEBC9D1),
    error = Color(0xFFA8412F),
    errorContainer = Color(0xFFFCE0D8),
    onErrorContainer = Color(0xFF5E1F12),
)

private val dark = darkColorScheme(
    primary = Color(0xFFF3A9BF),
    onPrimary = Color(0xFF551A30),
    primaryContainer = Color(0xFF6E2F47),
    onPrimaryContainer = Color(0xFFFCDFE7),
    secondary = Color(0xFFD9BCC7),
    onSecondary = Color(0xFF402A33),
    secondaryContainer = Color(0xFF563C47),
    onSecondaryContainer = Color(0xFFF9E1E7),
    tertiary = Color(0xFFB6CFAF),
    onTertiary = Color(0xFF24381F),
    tertiaryContainer = Color(0xFF3D5438),
    onTertiaryContainer = Color(0xFFDDEAD6),
    background = Color(0xFF2B1D24),
    onBackground = Color(0xFFF8E9ED),
    surface = Color(0xFF2B1D24),
    onSurface = Color(0xFFF8E9ED),
    surfaceVariant = Color(0xFF513B45),
    onSurfaceVariant = Color(0xFFDCC2CC),
    surfaceContainerLowest = Color(0xFF231820),
    surfaceContainerLow = Color(0xFF3A2932),
    surfaceContainer = Color(0xFF3F2D36),
    surfaceContainerHigh = Color(0xFF46323C),
    surfaceContainerHighest = Color(0xFF513B45),
    outline = Color(0xFFA98795),
    outlineVariant = Color(0xFF6B4F5B),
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
        bodyLarge = bodyLarge.text(), bodyMedium = bodyLarge.text(), bodySmall = bodyMedium.text(),
        labelLarge = labelLarge.text(FontWeight.Bold), labelMedium = labelMedium.text(FontWeight.SemiBold),
        labelSmall = labelSmall.text(FontWeight.Bold),
    )
}

@Composable
fun BlanketTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) dark else light, typography = typography, content = content)
}
