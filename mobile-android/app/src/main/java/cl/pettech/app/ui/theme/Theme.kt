package cl.pettech.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight

private val OrangeLight = lightColorScheme(
    primary = Orange700,
    onPrimary = Color.White,
    primaryContainer = Orange100,
    onPrimaryContainer = Ink900,
    secondary = Amber400,
    onSecondary = Ink900,
    secondaryContainer = Amber100,
    onSecondaryContainer = Ink900,
    background = Cream50,
    onBackground = Ink900,
    surface = Color.White,
    onSurface = Ink900,
    surfaceVariant = Orange50,
    onSurfaceVariant = Ink600,
    outlineVariant = Color(0xFFEFE3D5),
    error = ErrorRed,
    errorContainer = ErrorContainer,
    onErrorContainer = Color(0xFF410E0B),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFFFBF7),
    surfaceContainer = Color(0xFFFFF6EC),
    surfaceContainerHigh = Color(0xFFFFF2E4),
    surfaceContainerHighest = Color(0xFFFCEBDA),
)

private val OrangeDark = darkColorScheme(
    primary = Color(0xFFFFB77C),
    onPrimary = Color(0xFF4A2800),
    primaryContainer = Orange800,
    onPrimaryContainer = Orange50,
    secondary = Color(0xFFFFCF8F),
    onSecondary = Color(0xFF452B00),
    background = SurfaceDark,
    onBackground = Color(0xFFEDE0D6),
    surface = SurfaceDarkVariant,
    onSurface = Color(0xFFEDE0D6),
    surfaceVariant = Color(0xFF3A3029),
    onSurfaceVariant = Color(0xFFD6C3B4),
    surfaceContainerLowest = Color(0xFF15120F),
    surfaceContainerLow = Color(0xFF221D19),
    surfaceContainer = Color(0xFF26211D),
    surfaceContainerHigh = Color(0xFF312A25),
    surfaceContainerHighest = Color(0xFF3C342E),
)

private val GreyLight = lightColorScheme(
    primary = Slate700,
    onPrimary = Color.White,
    primaryContainer = Slate100,
    onPrimaryContainer = SlateInk900,
    secondary = Orange500,
    onSecondary = Color.White,
    secondaryContainer = Amber100,
    onSecondaryContainer = SlateInk900,
    background = Mist50,
    onBackground = SlateInk900,
    surface = Color.White,
    onSurface = SlateInk900,
    surfaceVariant = Slate50,
    onSurfaceVariant = SlateInk600,
    outlineVariant = Color(0xFFE2E6EA),
    error = ErrorRed,
    errorContainer = ErrorContainer,
    onErrorContainer = Color(0xFF410E0B),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFAFBFB),
    surfaceContainer = Color(0xFFF4F5F6),
    surfaceContainerHigh = Color(0xFFF0F2F3),
    surfaceContainerHighest = Color(0xFFE9ECEE),
)

private val GreyDark = darkColorScheme(
    primary = Color(0xFFBFC7CF),
    onPrimary = Color(0xFF283037),
    primaryContainer = Slate800,
    onPrimaryContainer = Slate50,
    secondary = Color(0xFFFFB77C),
    onSecondary = Color(0xFF4A2800),
    background = SlateSurfaceDark,
    onBackground = Color(0xFFE1E3E5),
    surface = SlateSurfaceDarkVariant,
    onSurface = Color(0xFFE1E3E5),
    surfaceVariant = Color(0xFF2E3338),
    onSurfaceVariant = Color(0xFFC2C7CC),
    surfaceContainerLowest = Color(0xFF111416),
    surfaceContainerLow = Color(0xFF1D2124),
    surfaceContainer = Color(0xFF22262A),
    surfaceContainerHigh = Color(0xFF2C3034),
    surfaceContainerHighest = Color(0xFF373B3F),
)

private val BaseTypography = Typography()

private val PetTechTypography = BaseTypography.copy(
    headlineMedium = BaseTypography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = BaseTypography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = BaseTypography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
)

@Composable
fun PetTechTheme(
    appTheme: AppTheme = AppTheme.NARANJA,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val scheme = when (appTheme) {
        AppTheme.NARANJA -> if (darkTheme) OrangeDark else OrangeLight
        AppTheme.GRIS -> if (darkTheme) GreyDark else GreyLight
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = PetTechTypography,
        content = content,
    )
}
