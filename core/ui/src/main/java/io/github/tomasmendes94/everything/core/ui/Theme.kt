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
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** Every colour of T. No screen makes its own. */
object Palette {
    val Paper = Color(0xFFF5FAFB)
    val Sky = Color(0xFFE1F4F8)
    val Ink = Color(0xFF102C42)
    val Muted = Color(0xFF485F70)
    val Line = Color(0xFFCDDDE3)
    val Outline = Color(0xFF637F8D)
    val Action = Color(0xFF1748BF)
    val Wash = Color(0xFFEBF1FF)

    /** The orange dot of T's icon: where you are on a line. It never means good or bad, and no text has it. */
    val Stop = Color(0xFFFF753A)
    val Teal = Color(0xFF006E67)
    val Navy = Color(0xFF143D70)
    val Mint = Color(0xFFDCF5EA)
    val Amber = Color(0xFF87450B)
    val Sand = Color(0xFFFFE8CC)
    val Red = Color(0xFFA32D3B)
    val Blush = Color(0xFFFFE5E8)

    /** Only in drawings. */
    val Water = Color(0xFFA6DDE9)
    val Sea = Color(0xFF22B7A1)
}

/** A colour with a meaning: [soft] behind text, [strong] for a line or a bar, [ink] for text and icons on [soft] or on white. */
@Immutable
class Tone(val soft: Color, val strong: Color, val ink: Color) {
    companion object {
        /** Health, listening, income, and what is in order. */
        val Good = Tone(Palette.Mint, Palette.Teal, Palette.Teal)

        /** Money that goes out, books, passwords. */
        val Navy = Tone(Palette.Wash, Palette.Navy, Palette.Navy)

        /** The one that you chose. */
        val Action = Tone(Palette.Wash, Palette.Action, Palette.Action)

        /** Look at this, and a birthday today. */
        val Warn = Tone(Palette.Sand, Palette.Amber, Palette.Amber)

        /** An error, or over the limit. */
        val Bad = Tone(Palette.Blush, Palette.Red, Palette.Red)

        /** Neither. */
        val Plain = Tone(Palette.Paper, Palette.Outline, Palette.Muted)
    }
}

private val Colors = with(Palette) {
    lightColorScheme(
        primary = Action, onPrimary = Color.White, primaryContainer = Wash, onPrimaryContainer = Action,
        secondary = Navy, onSecondary = Color.White, secondaryContainer = Wash, onSecondaryContainer = Action,
        tertiary = Teal, onTertiary = Color.White, tertiaryContainer = Mint, onTertiaryContainer = Teal,
        background = Color.White, onBackground = Ink, surface = Color.White, onSurface = Ink,
        surfaceVariant = Paper, onSurfaceVariant = Muted, surfaceTint = Color.White,
        surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color.White,
        surfaceContainerHigh = Color.White, surfaceContainerHighest = Paper,
        inverseSurface = Ink, inverseOnSurface = Color.White, inversePrimary = Water,
        outline = Outline, outlineVariant = Line,
        error = Red, onError = Color.White, errorContainer = Blush, onErrorContainer = Red,
    )
}

@OptIn(ExperimentalTextApi::class)
private fun sans(weight: Int) = Font(R.font.google_sans_flex, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

private val Sans = FontFamily(sans(400), sans(450), sans(480), sans(550), sans(650), sans(700))

/** For titles and big figures. */
private val Bricolage = FontFamily(Font(R.font.bricolage_grotesque_bold, FontWeight.Bold))

/** Figures are all as wide as each other, so that they line up under each other and do not jump. */
private const val TABULAR = "tnum"

private fun sans(size: Int, line: Int, weight: Int, spacing: Double = 0.0) = TextStyle(
    fontFamily = Sans, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(weight), letterSpacing = spacing.em, fontFeatureSettings = TABULAR,
)

private fun title(size: Int, line: Int, spacing: Double) =
    TextStyle(fontFamily = Bricolage, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight.Bold, letterSpacing = spacing.em)

private val Type = Typography(
    // Figures: nearly no tightening, or a comma runs into the digit after it.
    displayLarge = title(56, 60, -0.005), displayMedium = title(44, 48, -0.03), displaySmall = title(36, 41, -0.02),
    headlineLarge = title(32, 37, -0.02), headlineMedium = title(29, 34, 0.0), headlineSmall = title(24, 29, -0.02),
    titleLarge = title(21, 25, -0.015), titleMedium = sans(17, 22, 650, -0.01), titleSmall = sans(15, 20, 650),
    bodyLarge = sans(16, 23, 450), bodyMedium = sans(15, 21, 450), bodySmall = sans(14, 19, 480),
    labelLarge = sans(15, 20, 650), labelMedium = sans(14, 18, 650), labelSmall = sans(13, 17, 550),
)

/** For what you type over letter by letter: codes, passwords that show, and exact hosts. */
val MonoText @Composable get() = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace)

/** The corners of a button or a field. */
val ControlShape = RoundedCornerShape(10.dp)

private val Corners = Shapes(
    extraSmall = ControlShape, small = RoundedCornerShape(8.dp), medium = ControlShape, large = RoundedCornerShape(12.dp), extraLarge = RoundedCornerShape(16.dp),
)

/** T's own look: always light, also when the device is in dark mode, and the same on every wallpaper. */
@Composable
fun TTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = Colors, typography = Type, shapes = Corners, content = content)

/** Draws behind the system bars, with dark icons in them: T is light when the device is dark. */
fun ComponentActivity.lightEdgeToEdge() = SystemBarStyle.light(TRANSPARENT, TRANSPARENT).let { enableEdgeToEdge(it, it) }
