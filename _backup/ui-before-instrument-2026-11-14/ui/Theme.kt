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
import com.anandu.windsor.R

/**
 * AMOLED palette: true-black floor (pixels off), near-black cards with hairline edges, and
 * coloured accents. The name `cyan` is the primary accent (celadon aqua, after the car's Celadon
 * Blue); `lime` marks live things (charging, AC running); `ink` is content drawn on a filled accent.
 */
object Palette {
    val background = Color(0xFF000000)
    val backgroundTop = Color(0xFF000000)
    val surface = Color(0xFF0D0D0F)
    val surfaceHigh = Color(0xFF18181B)
    /** Card fill and hairline border. */
    val glass = Color(0xFF0D0D0F)
    val glassStrong = Color(0xFF1C1C20)
    val hairline = Color(0x1FFFFFFF)
    val outline = Color(0xFF2A2A2F)
    val text = Color(0xFFF4F4F5)
    val muted = Color(0xFF9B9BA4)
    val faint = Color(0xFF66666E)
    /** Primary accent: celadon aqua. */
    val cyan = Color(0xFF4FE3D0)
    val cyanDeep = Color(0xFF1C9C8F)
    /** Highlight for live/active things (charging, AC running). */
    val lime = Color(0xFFC6F94A)
    val green = Color(0xFF34D399)
    val greenDeep = Color(0xFF10B981)
    val amber = Color(0xFFFBBF24)
    val red = Color(0xFFFB5C7C)
    val blue = Color(0xFF7AA7FF)
    /** Content drawn on a filled accent (aqua, lime, green, amber). */
    val ink = Color(0xFF000000)
    /** Soft light used where the light theme had shadows (under the car, around pills). */
    val glow = Color(0xFF4FE3D0)
}

@OptIn(ExperimentalTextApi::class)
private fun variable(res: Int, weight: Int) =
    Font(res, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

object Fonts {
    val display = FontFamily(variable(R.font.sora, 400), variable(R.font.sora, 500), variable(R.font.sora, 600), variable(R.font.sora, 700))
    val body = FontFamily(variable(R.font.manrope, 400), variable(R.font.manrope, 500), variable(R.font.manrope, 600), variable(R.font.manrope, 700))
}

private val base = Typography()

private fun TextStyle.body() = copy(fontFamily = Fonts.body)
private fun TextStyle.display() = copy(fontFamily = Fonts.display)

private val typography = Typography(
    displayLarge = base.displayLarge.display(), displayMedium = base.displayMedium.display(), displaySmall = base.displaySmall.display(),
    headlineLarge = base.headlineLarge.display(), headlineMedium = base.headlineMedium.display(), headlineSmall = base.headlineSmall.display(),
    titleLarge = base.titleLarge.display(), titleMedium = base.titleMedium.body(), titleSmall = base.titleSmall.body(),
    bodyLarge = base.bodyLarge.body(), bodyMedium = base.bodyMedium.body(), bodySmall = base.bodySmall.body(),
    labelLarge = base.labelLarge.body(), labelMedium = base.labelMedium.body(), labelSmall = base.labelSmall.body(),
)

@Composable
fun WindsorTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.cyan,
            onPrimary = Palette.ink,
            primaryContainer = Palette.cyanDeep.copy(alpha = 0.25f),
            onPrimaryContainer = Palette.text,
            secondary = Palette.green,
            onSecondary = Palette.ink,
            secondaryContainer = Palette.cyan.copy(alpha = 0.18f),
            onSecondaryContainer = Palette.text,
            background = Palette.background,
            onBackground = Palette.text,
            surface = Palette.surface,
            onSurface = Palette.text,
            surfaceVariant = Palette.surfaceHigh,
            onSurfaceVariant = Palette.muted,
            surfaceContainer = Palette.surface,
            surfaceContainerHigh = Palette.surfaceHigh,
            surfaceContainerHighest = Palette.surfaceHigh,
            surfaceContainerLow = Palette.surface,
            outline = Palette.outline,
            outlineVariant = Palette.hairline,
            error = Palette.red,
        ),
        typography = typography,
        content = content,
    )
}
