package com.anandu.windsor.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.em
import com.anandu.windsor.R

object Palette {
    val background = Color(0xFF191B19)
    val surface = Color(0xFF252824)
    val surfaceHigh = Color(0xFF32352F)
    val glass = surface
    val glassStrong = surfaceHigh
    val hairline = Color(0xFF484C43)
    val outline = Color(0xFF92978A)
    val text = Color(0xFFF7F4EC)
    val muted = Color(0xFFC6C8BB)
    val faint = Color(0xFFA8AE9F)
    val cyan = Color(0xFFFF995D)
    val lime = Color(0xFFC2DA8B)
    val green = Color(0xFFA5D6A4)
    val amber = Color(0xFFF3CD79)
    val red = Color(0xFFFFA3A2)
    val blue = Color(0xFFABC9FF)
    /** Foreground on a filled accent or warning. */
    val ink = Color(0xFF271C12)
    val night = Color(0xFF141613)
    val onNight = text
    val onNightMuted = faint
}

@OptIn(ExperimentalTextApi::class)
private fun sans(weight: Int) =
    Font(R.font.instrument_sans, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

object Fonts {
    val body = FontFamily(sans(400), sans(500), sans(600), sans(700))
    val display = body
    val mono = FontFamily(
        Font(R.font.plex_mono_regular, FontWeight.Normal), Font(R.font.plex_mono_medium, FontWeight.Medium),
        Font(R.font.plex_mono_medium, FontWeight.SemiBold), Font(R.font.plex_mono_medium, FontWeight.Bold),
    )
}

private val base = Typography()
private val zero = TextUnit(0f, TextUnitType.Sp)

// Line height follows the text size (1.35×), so small wrapped text does not inherit body-size gaps.
private fun TextStyle.body() = copy(fontFamily = Fonts.body, letterSpacing = zero, lineHeight = 1.35.em)
private fun TextStyle.display() = copy(fontFamily = Fonts.display, letterSpacing = zero, fontWeight = FontWeight.SemiBold, lineHeight = 1.12.em)

private val typography = Typography(
    displayLarge = base.displayLarge.display(), displayMedium = base.displayMedium.display(), displaySmall = base.displaySmall.display(),
    headlineLarge = base.headlineLarge.display(), headlineMedium = base.headlineMedium.display(), headlineSmall = base.headlineSmall.display(),
    titleLarge = base.titleLarge.body(), titleMedium = base.titleMedium.body(), titleSmall = base.titleSmall.body(),
    bodyLarge = base.bodyLarge.body(), bodyMedium = base.bodyMedium.body(), bodySmall = base.bodySmall.body(),
    labelLarge = base.labelLarge.body(), labelMedium = base.labelMedium.body(), labelSmall = base.labelSmall.body(),
)

@Composable
fun WindsorTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.cyan,
            onPrimary = Palette.ink,
            primaryContainer = Palette.surfaceHigh,
            onPrimaryContainer = Palette.text,
            secondary = Palette.lime,
            onSecondary = Palette.ink,
            secondaryContainer = Palette.surfaceHigh,
            onSecondaryContainer = Palette.text,
            tertiary = Palette.green,
            onTertiary = Palette.ink,
            background = Palette.background,
            onBackground = Palette.text,
            surface = Palette.surface,
            onSurface = Palette.text,
            surfaceVariant = Palette.surfaceHigh,
            onSurfaceVariant = Palette.muted,
            surfaceContainerLowest = Palette.night,
            surfaceContainerLow = Palette.background,
            surfaceContainer = Palette.surface,
            surfaceContainerHigh = Palette.surfaceHigh,
            surfaceContainerHighest = Palette.surfaceHigh,
            inverseSurface = Palette.text,
            inverseOnSurface = Palette.night,
            inversePrimary = Palette.ink,
            surfaceTint = Palette.cyan,
            outline = Palette.outline,
            outlineVariant = Palette.hairline,
            error = Palette.red,
            onError = Palette.ink,
        ),
        typography = typography,
        content = content,
    )
}
