package app.mapsvoice.cards

import android.graphics.Typeface
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// The colourways of BYD Destroyer Services / Assistant (Nebula, Aurora, Prism). The card receives "theme" from
// BYD Destroyer Services' get_car_info reply; unknown/missing values fall back to Nebula.
private val NebulaLight = lightColorScheme(
    primary = Color(0xFF513FC6), onPrimary = Color.White,
    primaryContainer = Color(0xFFC9C2FF), onPrimaryContainer = Color(0xFF534E82),
    secondary = Color(0xFF5D588D), secondaryContainer = Color(0xFFE5E0F3), onSecondaryContainer = Color(0xFF474554),
    tertiary = Color(0xFF844600), tertiaryContainer = Color(0xFFFFDCC2),
    surface = Color(0xFFFCF8FF), surfaceContainer = Color(0xFFF1ECF8), surfaceContainerLowest = Color.White,
    surfaceContainerHigh = Color(0xFFEBE6F2), surfaceContainerHighest = Color(0xFFE5E0EC),
    onSurface = Color(0xFF1C1B23), onSurfaceVariant = Color(0xFF474554),
    error = Color(0xFFBA1A1A), errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
)
private val NebulaDark = darkColorScheme(
    primary = Color(0xFFC7BFFF), onPrimary = Color(0xFF29009F),
    primaryContainer = Color(0xFF464074), onPrimaryContainer = Color(0xFFB5AEEA),
    secondary = Color(0xFFC7C0FC), secondaryContainer = Color(0xFF35343D), onSecondaryContainer = Color(0xFFE5E0EC),
    tertiary = Color(0xFFFFB77B), tertiaryContainer = Color(0xFF6B3800),
    surface = Color(0xFF13121A), surfaceContainer = Color(0xFF201F27), surfaceContainerLowest = Color(0xFF0E0D15),
    surfaceContainerHigh = Color(0xFF2A2931), surfaceContainerHighest = Color(0xFF35343D),
    onSurface = Color(0xFFE5E0EC), onSurfaceVariant = Color(0xFFC8C4D6),
    error = Color(0xFFFFB4AB), errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
)

private val AuroraLight = lightColorScheme(
    primary = Color(0xFF0088B8), onPrimary = Color.White,
    primaryContainer = Color(0xFFB2F0E2), onPrimaryContainer = Color(0xFF004D48),
    secondary = Color(0xFF2E6B6B), secondaryContainer = Color(0xFFD2E8E7), onSecondaryContainer = Color(0xFF0F2020),
    tertiary = Color(0xFF006B66), tertiaryContainer = Color(0xFFB2F0E2),
    surface = Color(0xFFF4FBFA), surfaceContainer = Color(0xFFE6F4F3), surfaceContainerLowest = Color.White,
    surfaceContainerHigh = Color(0xFFDFF1F0), surfaceContainerHighest = Color(0xFFD2E8E7),
    onSurface = Color(0xFF0F2020), onSurfaceVariant = Color(0xFF3A5252),
    error = Color(0xFFBA1A1A), errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
)
private val AuroraDark = darkColorScheme(
    primary = Color(0xFF34E8C0), onPrimary = Color(0xFF00241E),
    primaryContainer = Color(0xFF004F4D), onPrimaryContainer = Color(0xFFA8F7E6),
    secondary = Color(0xFF9DD0CE), secondaryContainer = Color(0xFF203336), onSecondaryContainer = Color(0xFFE0F2F1),
    tertiary = Color(0xFF4CC9FF), tertiaryContainer = Color(0xFF004A77),
    surface = Color(0xFF0A1416), surfaceContainer = Color(0xFF132123), surfaceContainerLowest = Color(0xFF060D0F),
    surfaceContainerHigh = Color(0xFF172729), surfaceContainerHighest = Color(0xFF203336),
    onSurface = Color(0xFFE0F2F1), onSurfaceVariant = Color(0xFFB0CACA),
    error = Color(0xFFFFB4AB), errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
)

private val PrismLight = lightColorScheme(
    primary = Color(0xFF9C1F68), onPrimary = Color.White,
    primaryContainer = Color(0xFFFFD0E2), onPrimaryContainer = Color(0xFF64123C),
    secondary = Color(0xFF7B4A5F), secondaryContainer = Color(0xFFF0D5DF), onSecondaryContainer = Color(0xFF26161E),
    tertiary = Color(0xFF7F4796), tertiaryContainer = Color(0xFFF5D9FF),
    surface = Color(0xFFFFF8FA), surfaceContainer = Color(0xFFFAEAF0), surfaceContainerLowest = Color.White,
    surfaceContainerHigh = Color(0xFFF7E2EA), surfaceContainerHighest = Color(0xFFF0D5DF),
    onSurface = Color(0xFF26161E), onSurfaceVariant = Color(0xFF5A3E4A),
    error = Color(0xFFBA1A1A), errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
)
private val PrismDark = darkColorScheme(
    primary = Color(0xFFFF5C8A), onPrimary = Color(0xFF3B0318),
    primaryContainer = Color(0xFF6E2042), onPrimaryContainer = Color(0xFFFFC9DC),
    secondary = Color(0xFFE3BACB), secondaryContainer = Color(0xFF392731), onSecondaryContainer = Color(0xFFF8E6EE),
    tertiary = Color(0xFFE879F9), tertiaryContainer = Color(0xFF6A1B7A),
    surface = Color(0xFF150D12), surfaceContainer = Color(0xFF261820), surfaceContainerLowest = Color(0xFF0E080B),
    surfaceContainerHigh = Color(0xFF2C1D26), surfaceContainerHighest = Color(0xFF392731),
    onSurface = Color(0xFFF8E6EE), onSurfaceVariant = Color(0xFFCDB3BF),
    error = Color(0xFFFFB4AB), errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
)

private fun schemeFor(dark: Boolean, themeId: String?): ColorScheme = when (themeId) {
    "aurora" -> if (dark) AuroraDark else AuroraLight
    "prism" -> if (dark) PrismDark else PrismLight
    else -> if (dark) NebulaDark else NebulaLight
}

/** The cards' fonts, given by Maps' side: the font of Maps' own text, as in the music card. */
internal class Fonts(regular: Typeface, medium: Typeface) {
    private val regular = FontFamily(regular)
    private val bold = FontFamily(Typeface.create(medium, FontWeight.Bold.weight, false))
    private val medium = FontFamily(medium)

    // Numbers and titles in medium. A loaded font has one weight, so each style names the font of its weight.
    val typography = Typography().run {
        copy(
            displaySmall = displaySmall.medium(), headlineSmall = headlineSmall.medium(),
            headlineMedium = headlineMedium.copy(fontFamily = bold, fontWeight = FontWeight.Bold, letterSpacing = 0.sp),
            titleLarge = titleLarge.medium(), titleMedium = titleMedium.medium(), labelLarge = labelLarge.medium(),
            bodyLarge = bodyLarge.regular(), bodyMedium = bodyMedium.regular(),
        )
    }

    // No extra space between letters: Material's is meant for Roboto.
    private fun TextStyle.medium() = copy(fontFamily = medium, fontWeight = FontWeight.Medium, letterSpacing = 0.sp)
    private fun TextStyle.regular() = copy(fontFamily = regular, fontWeight = FontWeight.Normal, letterSpacing = 0.sp)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CardTheme(dark: Boolean, fonts: Fonts, themeId: String? = null, content: @Composable () -> Unit) = MaterialExpressiveTheme(
    colorScheme = schemeFor(dark, themeId),
    motionScheme = MotionScheme.expressive(),
    typography = fonts.typography,
    content = content,
)
