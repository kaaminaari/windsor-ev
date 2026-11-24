package com.anandu.windsor.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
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

/**
 * "Paper and ink": the app reads like a well-printed owner's manual. Warm paper, black ink, hairline
 * rules instead of boxes, and one signal orange kept for things that are live (charging, cooling).
 *
 * Names are kept from the earlier themes so every screen picks the new look up:
 * `text` is ink, `cyan` is the "selected / tap me" colour (also ink), `ink` is what is drawn ON a
 * filled colour (paper), `lime` is the live orange.
 */
object Palette {
    /** Page: warm paper. */
    val background = Color(0xFFEDEAE3)
    val backgroundTop = Color(0xFFEDEAE3)
    /** Raised paper: tiles, fields, sheets. */
    val surface = Color(0xFFF7F5F0)
    /** Pressed / filled paper: tracks, inputs, active rows. */
    val surfaceHigh = Color(0xFFE2DED5)
    val glass = Color(0xFFF7F5F0)
    val glassStrong = Color(0xFFD8D3C8)
    /** Printed rule between sections and rows. */
    val hairline = Color(0xFFD3CEC3)
    val outline = Color(0xFFB9B3A6)
    /** Ink and its two lighter strengths. */
    val text = Color(0xFF161513)
    val muted = Color(0xFF6B675F)
    val faint = Color(0xFF9C978C)
    /** Selected / interactive: ink. */
    val cyan = Color(0xFF161513)
    val cyanDeep = Color(0xFF3A3833)
    /** Live: signal orange (charging, cooling running, the switch light). */
    val lime = Color(0xFFE2531A)
    // Status inks, dark enough to read as text on paper.
    val green = Color(0xFF1F7A47)
    val greenDeep = Color(0xFF17603A)
    val amber = Color(0xFFA86400)
    val red = Color(0xFFC2321D)
    val blue = Color(0xFF2B5BC4)
    /** Drawn on a filled colour (ink, orange, red…): paper. */
    val ink = Color(0xFFF7F5F0)
    /** Soft contact shadow under the car. */
    val glow = Color(0xFF161513)
    /** The black strip (tab bar, toasts, slide-to-lock) and what sits on it. */
    val night = Color(0xFF161513)
    val onNight = Color(0xFFF2EFE8)
    val onNightMuted = Color(0xFF8E8A82)
}

@OptIn(ExperimentalTextApi::class)
private fun sans(weight: Int) =
    Font(R.font.instrument_sans, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

object Fonts {
    /**
     * Instrument Serif: headlines and the big numbers, as in a magazine. It has one weight, so every
     * weight maps to that one file (no fake bold).
     */
    val display = FontFamily(
        Font(R.font.instrument_serif, FontWeight.Normal), Font(R.font.instrument_serif, FontWeight.Medium),
        Font(R.font.instrument_serif, FontWeight.SemiBold), Font(R.font.instrument_serif, FontWeight.Bold),
    )
    /** Instrument Sans: everything you read. */
    val body = FontFamily(sans(400), sans(500), sans(600), sans(700))
    /** IBM Plex Mono: small labels, units and times, like the captions in a spec sheet. */
    val mono = FontFamily(
        Font(R.font.plex_mono_regular, FontWeight.Normal), Font(R.font.plex_mono_medium, FontWeight.Medium),
        Font(R.font.plex_mono_medium, FontWeight.SemiBold), Font(R.font.plex_mono_medium, FontWeight.Bold),
    )
}

private val base = Typography()
private val zero = TextUnit(0f, TextUnitType.Sp)

// Line height follows the text size (1.35×), so small wrapped text does not inherit body-size gaps.
private fun TextStyle.body() = copy(fontFamily = Fonts.body, letterSpacing = zero, lineHeight = 1.35.em)
private fun TextStyle.display() = copy(fontFamily = Fonts.display, letterSpacing = zero, fontWeight = FontWeight.Normal, lineHeight = 1.08.em)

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
        colorScheme = lightColorScheme(
            primary = Palette.text,
            onPrimary = Palette.ink,
            primaryContainer = Palette.surfaceHigh,
            onPrimaryContainer = Palette.text,
            secondary = Palette.lime,
            onSecondary = Palette.ink,
            secondaryContainer = Palette.surfaceHigh,
            onSecondaryContainer = Palette.text,
            tertiary = Palette.green,
            background = Palette.background,
            onBackground = Palette.text,
            surface = Palette.surface,
            onSurface = Palette.text,
            surfaceVariant = Palette.surfaceHigh,
            onSurfaceVariant = Palette.muted,
            surfaceContainerLowest = Palette.surface,
            surfaceContainerLow = Palette.surface,
            surfaceContainer = Palette.surface,
            surfaceContainerHigh = Palette.surface,
            surfaceContainerHighest = Palette.surfaceHigh,
            inverseSurface = Palette.night,
            inverseOnSurface = Palette.onNight,
            outline = Palette.outline,
            outlineVariant = Palette.hairline,
            error = Palette.red,
            onError = Palette.ink,
        ),
        typography = typography,
        content = content,
    )
}
