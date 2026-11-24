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
    // The dark system greys and status colours iPhone apps use: black floor, grey grouped panels.
    val background = Color(0xFF000000)
    val backgroundTop = Color(0xFF000000)
    val surface = Color(0xFF1C1C1E)
    val surfaceHigh = Color(0xFF2C2C2E)
    /** Card fill (flat, no border). */
    val glass = Color(0xFF1C1C1E)
    val glassStrong = Color(0xFF3A3A3C)
    val hairline = Color(0xFF38383A)
    val outline = Color(0xFF48484A)
    val text = Color(0xFFFFFFFF)
    val muted = Color(0xFF98989F)
    val faint = Color(0xFF636366)
    /** The app's one tint: celadon aqua, after the car's paint. Used for anything you can tap. */
    val cyan = Color(0xFF63E6D6)
    val cyanDeep = Color(0xFF2A9D8F)
    /** Energy going in or running (charging, AC on): green, as on the battery icon. */
    val lime = Color(0xFF30D158)
    val green = Color(0xFF30D158)
    val greenDeep = Color(0xFF248A3D)
    val amber = Color(0xFFFF9F0A)
    val red = Color(0xFFFF453A)
    val blue = Color(0xFF0A84FF)
    /** Content drawn on a filled accent. */
    val ink = Color(0xFF000000)
    val glow = Color(0xFF63E6D6)
}

object Fonts {
    // Inter throughout: one clean sans for text, titles and numbers.
    private val inter = FontFamily(
        Font(R.font.inter_regular, FontWeight.Normal), Font(R.font.inter_medium, FontWeight.Medium),
        Font(R.font.inter_semibold, FontWeight.SemiBold), Font(R.font.inter_bold, FontWeight.Bold),
    )
    val display = inter
    val body = inter
}

private val base = Typography()

// Inter is drawn to sit tight; Android's default extra letter spacing makes it look loose.
private fun TextStyle.body() = copy(fontFamily = Fonts.body, letterSpacing = androidx.compose.ui.unit.TextUnit(0f, androidx.compose.ui.unit.TextUnitType.Sp), lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified)
private fun TextStyle.display() = copy(fontFamily = Fonts.display, letterSpacing = androidx.compose.ui.unit.TextUnit(0f, androidx.compose.ui.unit.TextUnitType.Sp), lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified)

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
