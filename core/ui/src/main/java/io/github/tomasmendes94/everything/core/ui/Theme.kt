package io.github.tomasmendes94.everything.core.ui

import android.graphics.Color.TRANSPARENT
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A colour with a meaning: [soft] behind text, [strong] for a line or a bar, [ink] for text and icons on [soft]. */
@Immutable
class Tone(val soft: Color, val strong: Color, val ink: Color) {
    companion object {
        val Orange = Tone(Color(0xFFFFE1D3), Color(0xFFF97B45), Color(0xFF6B2406))
        val Amber = Tone(Color(0xFFFFE29A), Color(0xFFE5A100), Color(0xFF553A00))
        val Teal = Tone(Color(0xFFA6F1E2), Color(0xFF12B39C), Color(0xFF00473D))
        val Violet = Tone(Color(0xFFE7DCFF), Color(0xFF8C5CF0), Color(0xFF43218F))
        val Indigo = Tone(Color(0xFFDDE2FF), Color(0xFF5166E0), Color(0xFF1E2F8C))
        val Pink = Tone(Color(0xFFFFD9E5), Color(0xFFE8538A), Color(0xFF7A1240))
    }
}

/** Behind the top of a screen: each part of T has its own. */
object Tint {
    val App = Color(0xFFE3E7FF)
    val Health = Color(0xFFD3F3EA)
    val Birthdays = Color(0xFFFFE3EC)
    val Audiobooks = Color(0xFFFFEBD2)
    val Books = Color(0xFFE9E1FF)
    val Money = Color(0xFFD9EEFF)
    val Alerts = Color(0xFFFFE6E0)
    val Lisbon = Color(0xFFFFF1C4)
    val Passwords = Color(0xFFDFE7EF)
}

private val Page = Color(0xFFF2F3FB)
private val Tile = Color(0xFFF1F3FA)
private val Ink = Color(0xFF1B1C22)

private val Colors = lightColorScheme(
    primary = Color(0xFF3548C2), onPrimary = Color.White,
    primaryContainer = Tone.Indigo.soft, onPrimaryContainer = Tone.Indigo.ink,
    secondary = Color(0xFF4C5578), onSecondary = Color.White,
    secondaryContainer = Tone.Indigo.soft, onSecondaryContainer = Tone.Indigo.ink,
    tertiary = Tone.Pink.strong, onTertiary = Color.White,
    tertiaryContainer = Tone.Pink.soft, onTertiaryContainer = Tone.Pink.ink,
    background = Page, onBackground = Ink,
    surface = Color.White, onSurface = Ink,
    surfaceVariant = Color(0xFFE3E6F0), onSurfaceVariant = Color(0xFF555866),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF7F8FD), surfaceContainer = Tile,
    surfaceContainerHigh = Color.White, surfaceContainerHighest = Tile,
    outline = Color(0xFF7B7E8C), outlineVariant = Color(0xFFDCDFEA),
    error = Color(0xFFB3261E), onError = Color.White, errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF5C130E),
)

@OptIn(ExperimentalTextApi::class)
private fun sans(weight: Int) = Font(R.font.google_sans_flex, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

private val Sans = FontFamily(sans(400), sans(500), sans(600), sans(700))

private fun style(size: Int, line: Int, weight: Int = 400, spacing: Double = 0.0) =
    TextStyle(fontFamily = Sans, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(weight), letterSpacing = spacing.sp)

private val Type = Typography(
    displayLarge = style(56, 60, 500, -1.5), displayMedium = style(44, 48, 500, -1.0), displaySmall = style(36, 40, 500, -0.6),
    headlineLarge = style(32, 38, 500, -0.4), headlineMedium = style(28, 34, 500, -0.3), headlineSmall = style(24, 30, 500, -0.2),
    titleLarge = style(21, 27, 500), titleMedium = style(16, 22, 600), titleSmall = style(14, 20, 600),
    bodyLarge = style(16, 23), bodyMedium = style(15, 21), bodySmall = style(13, 18),
    labelLarge = style(15, 20, 500), labelMedium = style(13, 17, 500), labelSmall = style(12, 16, 500),
)

private val Corners = Shapes(
    extraSmall = RoundedCornerShape(14.dp), small = RoundedCornerShape(50), medium = RoundedCornerShape(24.dp),
    large = RoundedCornerShape(28.dp), extraLarge = RoundedCornerShape(32.dp),
)

/** T's own look: always light, also when the device is in dark mode, and the same on every wallpaper. */
@Composable
fun TTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = Colors, typography = Type, shapes = Corners, content = content)

/** Draws behind the system bars, with dark icons in them: T is light when the device is dark. */
fun ComponentActivity.lightEdgeToEdge() = SystemBarStyle.light(TRANSPARENT, TRANSPARENT).let { enableEdgeToEdge(it, it) }
