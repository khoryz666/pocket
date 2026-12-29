package io.github.khoryz666.pocket.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import io.github.khoryz666.pocket.R

/**
 * The colours of one pair of jeans, by day or by night.
 * The page and the card are both strong colours, so each has its own ink.
 */
class Look(
    val page: Color, val onPage: Color, val card: Color, val onCard: Color,
    /** Stands out on the card. */
    val accent: Color,
    val cloth: Color, val onCloth: Color, val thread: Color, val rivet: Color, val onRivet: Color,
)

/** From Sanzo Wada's "A Dictionary of Color Combinations" (1933). The number is the combination's. */
enum class Jeans(val label: String, val day: Look, val night: Look) {
    PLUM(
        "Plum", // 253: Apricot Orange, Lemon Yellow, Cotinga Purple
        Look(Color(0xFFF68C50), Color(0xFF26061F), Color(0xFFF8ED43), Color(0xFF26061F), Color(0xFF501345), Color(0xFF501345), Color(0xFFFFF4D6), Color(0xFFF8ED43), Color(0xFFF8ED43), Color(0xFF26061F)),
        Look(Color(0xFF1C0617), Color(0xFFFFE3CF), Color(0xFF3B0E33), Color(0xFFFFE3CF), Color(0xFFF68C50), Color(0xFF64195A), Color(0xFFFFF4D6), Color(0xFFF8ED43), Color(0xFFF8ED43), Color(0xFF26061F)),
    ),
    LAGOON(
        "Lagoon", // 284: Sea Green, Apricot Yellow, Dusky Green, Eugenia Red
        Look(Color(0xFF00B49B), Color(0xFF00211D), Color(0xFFFFDD00), Color(0xFF00211D), Color(0xFF004F46), Color(0xFF004F46), Color(0xFFF4FFE0), Color(0xFFFFDD00), Color(0xFFE2625E), Color(0xFF1C0504)),
        Look(Color(0xFF001E1A), Color(0xFFD5F5EC), Color(0xFF003A33), Color(0xFFD5F5EC), Color(0xFFFFDD00), Color(0xFF005F54), Color(0xFFF4FFE0), Color(0xFFFFDD00), Color(0xFFE2625E), Color(0xFF1C0504)),
    ),
    LILAC(
        "Lilac", // 307: Grayish Lavender, Carmine, Cotinga Purple
        Look(Color(0xFFB5B1D8), Color(0xFF2A0824), Color(0xFFF1EEFF), Color(0xFF2A0824), Color(0xFFCC1236), Color(0xFFCC1236), Color(0xFFFFFFFF), Color(0xFFDDD9F6), Color(0xFFDDD9F6), Color(0xFF501345)),
        Look(Color(0xFF1B0717), Color(0xFFE6E2FA), Color(0xFF3A1133), Color(0xFFE6E2FA), Color(0xFFB5B1D8), Color(0xFFB80F30), Color(0xFFFFFFFF), Color(0xFFDDD9F6), Color(0xFFDDD9F6), Color(0xFF501345)),
    ),
    CARMINE(
        "Carmine", // 232: Carmine, Pinkish Cinnamon, Deep Indigo
        Look(Color(0xFFB90F30), Color(0xFFFFF6EE), Color(0xFFEEB480), Color(0xFF051230), Color(0xFF051230), Color(0xFF051230), Color(0xFFFFE9D6), Color(0xFFEEB480), Color(0xFFEEB480), Color(0xFF051230)),
        Look(Color(0xFF051230), Color(0xFFFFE9D6), Color(0xFF13254F), Color(0xFFFFE9D6), Color(0xFFEEB480), Color(0xFFB50F30), Color(0xFFFFF6EE), Color(0xFFEEB480), Color(0xFFEEB480), Color(0xFF051230)),
    ),
}

/** The cloth of the pockets, what is written on it, and the thread that holds it. */
val Cloth @Composable get() = MaterialTheme.colorScheme.primaryContainer
val OnCloth @Composable get() = MaterialTheme.colorScheme.onPrimaryContainer
val Thread @Composable get() = MaterialTheme.colorScheme.tertiary

/** Quieter than the text around it, on the page and on a card. */
const val QUIET = 0.82f
val Quiet @Composable get() = LocalContentColor.current.copy(alpha = QUIET)
val Faint @Composable get() = LocalContentColor.current.copy(alpha = 0.3f)

private fun Look.scheme() = lightColorScheme(
    primary = accent, onPrimary = card, primaryContainer = cloth, onPrimaryContainer = onCloth,
    secondary = rivet, onSecondary = onRivet,
    // The card can be as yellow as the thread, and Material looks the ink up by colour.
    tertiary = thread, onTertiary = onCard,
    background = page, onBackground = onPage,
    surface = card, onSurface = onCard, onSurfaceVariant = onCard.copy(alpha = QUIET),
    surfaceContainerLowest = card, surfaceContainerLow = card, surfaceContainer = card, surfaceContainerHigh = card,
    surfaceContainerHighest = onCard.copy(alpha = 0.12f).compositeOver(card),
    outline = onCard.copy(alpha = 0.6f), outlineVariant = onCard.copy(alpha = 0.3f),
)

private val barlow = FontFamily(Font(R.font.barlow_medium, FontWeight.Medium), Font(R.font.barlow_bold, FontWeight.Bold))

private fun text(size: Int, line: Int, bold: Boolean = false) =
    TextStyle(fontFamily = barlow, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium, fontSize = size.sp, lineHeight = line.sp)

private val type = Typography(
    displayLarge = text(72, 72, true), displayMedium = text(48, 50, true), displaySmall = text(40, 42, true),
    headlineLarge = text(34, 38, true), headlineMedium = text(28, 32, true), headlineSmall = text(24, 28, true),
    titleLarge = text(24, 28, true), titleMedium = text(20, 24, true), titleSmall = text(18, 22, true),
    bodyLarge = text(18, 24), bodyMedium = text(16, 20), bodySmall = text(15, 19),
    labelLarge = text(18, 22, true), labelMedium = text(15, 18, true), labelSmall = text(14, 16, true),
)

@Composable
fun PocketTheme(jeans: Jeans, content: @Composable () -> Unit) {
    val look = if (isSystemInDarkTheme()) jeans.night else jeans.day
    val view = LocalView.current
    // The clock goes by the page's colour, which can be dark by day.
    SideEffect {
        val window = (view.context as Activity).window
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = look.page.luminance() > 0.2f
    }
    MaterialTheme(colorScheme = look.scheme(), typography = type, content = content)
}
