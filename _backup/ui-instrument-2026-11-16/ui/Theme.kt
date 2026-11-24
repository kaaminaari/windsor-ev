package com.anandu.windsor.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.anandu.windsor.R

/**
 * AMOLED palette: true black floor, flat near-black cards tinted toward celadon, one accent. `cyan` is
 * the accent (celadon aqua, after the car's Celadon Blue); `lime` marks energy (charging, AC on).
 */
object Palette {
    // Greys are tinted toward the car's celadon, so the black reads as the car's own, not a stock dark theme.
    val background = Color(0xFF000000)
    val backgroundTop = Color(0xFF000000)
    val surface = Color(0xFF0B1010)
    val surfaceHigh = Color(0xFF151C1C)
    /** Card fill (flat, no border). */
    val glass = Color(0xFF0B1010)
    val glassStrong = Color(0xFF1B2424)
    val hairline = Color(0x14D8F0EC)
    val outline = Color(0xFF26302F)
    val text = Color(0xFFEAF0EF)
    val muted = Color(0xFF8C9997)
    val faint = Color(0xFF5A6664)
    /** Primary accent: celadon aqua, the car's own paint lifted for a black screen. */
    val cyan = Color(0xFF5ED8C6)
    val cyanDeep = Color(0xFF237D72)
    /** Energy going in or running (charging, AC on). */
    val lime = Color(0xFFB4E26A)
    // Status colours follow dashboard warning lamps: green fine, amber look, red act.
    val green = Color(0xFF63CF8E)
    val greenDeep = Color(0xFF3FA96C)
    val amber = Color(0xFFF0A63A)
    val red = Color(0xFFEF5A4C)
    val blue = Color(0xFF7FA6E8)
    /** Content drawn on a filled accent. */
    val ink = Color(0xFF041110)
    val glow = Color(0xFF5ED8C6)
}

object Fonts {
    /** Barlow Semi Condensed: numbers and headings, in the narrow style of car instrument clusters. */
    val display = FontFamily(
        Font(R.font.barlow_cond_medium, FontWeight.Normal), Font(R.font.barlow_cond_medium, FontWeight.Medium),
        Font(R.font.barlow_cond_semibold, FontWeight.SemiBold), Font(R.font.barlow_cond_bold, FontWeight.Bold),
    )
    /** Barlow: running text. */
    val body = FontFamily(
        Font(R.font.barlow_regular, FontWeight.Normal), Font(R.font.barlow_medium, FontWeight.Medium),
        Font(R.font.barlow_semibold, FontWeight.SemiBold), Font(R.font.barlow_semibold, FontWeight.Bold),
    )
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
