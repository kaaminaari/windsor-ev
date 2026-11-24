package com.anandu.windsor.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.NumberFormat
import java.util.Locale

/** Sheets and large surfaces. */
val CardShape = RoundedCornerShape(10.dp)
/** Tiles: crisp, like a printed card. */
val TileShape = RoundedCornerShape(6.dp)
/** Tags: almost square, like a label-maker strip. */
val ChipShape = RoundedCornerShape(3.dp)
/** Material buttons get the same softly squared corners as the app's own buttons. */
val ButtonShape = RoundedCornerShape(8.dp)

/**
 * A tile of raised paper. Used for the small boxes (home tiles, command buttons, stat tiles);
 * sections themselves have no box at all, only a rule above them.
 */
fun Modifier.glass(shape: androidx.compose.ui.graphics.Shape = TileShape, border: Color = Color.Unspecified): Modifier = this
    .clip(shape)
    .background(Palette.surface)
    .then(if (border != Color.Unspecified) Modifier.border(1.dp, border, shape) else Modifier)

/** A printed hairline rule. */
@Composable
fun Rule(modifier: Modifier = Modifier, color: Color = Palette.hairline) =
    Box(modifier.fillMaxWidth().height(1.dp).background(color))

/** The small caps caption used for every label: mono, spaced, quiet. */
@Composable
fun Caption(text: String, modifier: Modifier = Modifier, color: Color = Palette.muted, size: TextUnit = 11.sp, maxLines: Int = 1) =
    Text(
        text.uppercase(), modifier = modifier, color = color, fontFamily = Fonts.mono, fontSize = size,
        fontWeight = FontWeight.Medium, letterSpacing = 0.3.sp, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
    )

/**
 * A section of a page: a rule across the top, then the content. No box, no fill: on paper the
 * rule and the caption are enough to group things, the way a printed spec sheet does it.
 */
@Composable
fun GlassCard(modifier: Modifier = Modifier, padding: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth()) {
        Rule(color = Palette.text.copy(alpha = 0.85f))
        Column(Modifier.fillMaxWidth().padding(top = maxOf(padding, 12.dp), bottom = padding / 2), content = content)
    }
}

@Composable
fun SectionTitle(title: String, icon: ImageVector? = null, right: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, null, tint = Palette.muted, modifier = Modifier.size(15.dp))
            HGap(8.dp)
        }
        Caption(title, Modifier.weight(1f), color = Palette.text)
        right?.invoke()
    }
}

@Composable
fun SectionCard(title: String? = null, modifier: Modifier = Modifier, icon: ImageVector? = null, right: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) {
    GlassCard(modifier) {
        if (title != null) SectionTitle(title, icon, right)
        content()
    }
}

@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = Palette.text, sub: String? = null) {
    Column(modifier) {
        Caption(label, size = 10.sp, maxLines = 2)
        Gap(2.dp)
        Text(value, color = valueColor, fontFamily = Fonts.display, fontSize = 24.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip, style = tabular())
        if (sub != null) Text(sub, color = Palette.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun StatRow(vararg stats: Triple<String, String, Color>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        stats.forEach { (label, value, color) -> Stat(label, value, Modifier.weight(1f), color) }
    }
}

/** A small tile holding one figure. */
@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = Palette.text, valueSize: TextUnit = 26.sp) {
    Column(modifier.glass().padding(horizontal = 12.dp, vertical = 10.dp)) {
        Caption(label, size = 10.sp)
        Text(value, color = valueColor, fontFamily = Fonts.display, fontSize = valueSize, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip, style = tabular())
    }
}

/** A big serif figure with its unit set small in mono beside it ("66 %", "279 km"). */
@Composable
fun BigNumber(value: String, unit: String, size: TextUnit = 46.sp, color: Color = Palette.text) {
    val big = tabular().copy(fontFamily = Fonts.display, fontSize = size * 1.25f, fontWeight = FontWeight.Normal, letterSpacing = (-0.5).sp, lineHeight = size * 1.25f)
    val unitSize = (size.value * 0.26f).coerceAtLeast(12f).sp
    Row {
        FlowNumber(value, big, color, Modifier.alignByBaseline())
        Text(
            unit.trim(), modifier = Modifier.alignByBaseline().padding(start = 4.dp), color = Palette.muted,
            fontFamily = Fonts.mono, fontSize = unitSize, fontWeight = FontWeight.Medium,
        )
    }
}

enum class Tone(val fg: Color, val bg: Color, val border: Color) {
    SLATE(Palette.text, Palette.surfaceHigh, Palette.outline),
    CYAN(Palette.lime, Palette.lime.copy(alpha = 0.10f), Palette.lime.copy(alpha = 0.45f)),
    GREEN(Palette.green, Palette.green.copy(alpha = 0.10f), Palette.green.copy(alpha = 0.45f)),
    AMBER(Palette.amber, Palette.amber.copy(alpha = 0.10f), Palette.amber.copy(alpha = 0.45f)),
    ROSE(Palette.red, Palette.red.copy(alpha = 0.10f), Palette.red.copy(alpha = 0.45f)),
}

/** A printed tag: a thin outline, a mark or an icon, and the words in mono caps. */
@Composable
fun StatusChip(text: String, tone: Tone = Tone.SLATE, icon: ImageVector? = null) {
    Row(
        Modifier.clip(ChipShape).border(1.dp, tone.border, ChipShape).padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = tone.fg, modifier = Modifier.size(13.dp))
        else Box(Modifier.size(6.dp).background(tone.fg))
        HGap(6.dp)
        Caption(text, color = tone.fg, size = 11.sp)
    }
}

/** A tag without an icon. */
@Composable
fun Pill(text: String, color: Color) {
    Row(
        Modifier.clip(ChipShape).border(1.dp, color.copy(alpha = 0.45f), ChipShape).padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).background(color))
        HGap(6.dp)
        Caption(text, color = color, size = 11.sp)
    }
}

enum class Connection(val label: String, val color: Color) {
    CONNECTED("Connected", Palette.green), SYNCING("Syncing", Palette.lime), OFFLINE("Car offline", Palette.red),
}

/** A small square lamp and the state in mono; the lamp pulses while connected or syncing. */
@Composable
fun ConnectionPill(state: Connection, detail: String? = null) {
    val ping = rememberInfiniteTransition(label = "ping")
    val pingT = ping.animateFloat(0f, 1f, infiniteRepeatable(tween(1300, easing = LinearEasing)), label = "pingT")
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp), contentAlignment = Alignment.Center) {
            if (state != Connection.OFFLINE && !reducedMotion()) {
                // Read the animation inside graphicsLayer so only this layer redraws.
                Box(Modifier.size(8.dp).graphicsLayer { val p = pingT.value; scaleX = 1f + p * 1.2f; scaleY = 1f + p * 1.2f; alpha = 0.5f * (1f - p) }.background(state.color))
            }
            Box(Modifier.size(7.dp).background(state.color))
        }
        HGap(8.dp)
        Caption(state.label, color = state.color)
        if (detail != null) {
            Text("  $detail", color = Palette.muted, fontFamily = Fonts.mono, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A warning line: a coloured bar down the left edge, the icon and the words. */
@Composable
fun WarningRow(text: String, icon: ImageVector, tone: Tone) {
    // A tinted row with a full hairline in the tone's ink: the icon carries the status, no side stripe.
    Row(
        Modifier.fillMaxWidth().clip(ChipShape).background(tone.bg).border(1.dp, tone.fg.copy(alpha = 0.45f), ChipShape)
            .heightIn(min = 48.dp).padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tone.fg, modifier = Modifier.size(20.dp))
        HGap(10.dp)
        Text(text, color = Palette.text, fontSize = 14.sp, modifier = Modifier.weight(1f).padding(vertical = 12.dp, horizontal = 2.dp))
    }
}

/** A thin square-ended progress bar. */
@Composable
fun Meter(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(600), label = "meter")
    Box(modifier.fillMaxWidth().height(4.dp).background(Palette.glassStrong)) {
        Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(color))
    }
}

/** A plain bar chart: one bar per value, labels under every [labelEvery]th bar. The last bar is full ink. */
@Composable
fun BarChart(
    values: List<Double>,
    labels: List<String>,
    modifier: Modifier = Modifier,
    color: Color = Palette.cyan,
    highlightLast: Boolean = true,
    labelEvery: Int = 1,
    height: Dp = 140.dp,
) {
    val max = (values.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
    Column(modifier.fillMaxWidth()) {
        Canvas(Modifier.fillMaxWidth().height(height)) {
            if (values.isEmpty()) return@Canvas
            val slot = size.width / values.size
            val barWidth = (slot * 0.56f).coerceAtMost(24.dp.toPx())
            listOf(0.5f, 1f).forEach { f ->
                val y = size.height * (1 - f)
                drawLine(Palette.text.copy(alpha = 0.10f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
            drawLine(Palette.text, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            values.forEachIndexed { i, v ->
                val h = (v / max).toFloat() * size.height
                val x = i * slot + (slot - barWidth) / 2
                if (h > 0) {
                    val c = if (!highlightLast || i == values.lastIndex) color else color.copy(alpha = 0.28f)
                    drawRoundRect(c, Offset(x, size.height - h), Size(barWidth, h), CornerRadius(1.dp.toPx(), 1.dp.toPx()))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { i, label ->
                Text(
                    if (i % labelEvery == 0) label else "",
                    modifier = Modifier.weight(1f),
                    color = Palette.muted,
                    fontFamily = Fonts.mono,
                    fontSize = 9.sp,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
fun Gap(h: Dp = 12.dp) = Spacer(Modifier.height(h))

@Composable
fun HGap(w: Dp = 12.dp) = Spacer(Modifier.width(w))

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) =
    Text(text, color = Palette.muted, fontSize = 13.sp, lineHeight = 19.sp, modifier = modifier)

object Fmt {
    private val rupee = NumberFormat.getCurrencyInstance(Locale("en", "IN")).apply { maximumFractionDigits = 0 }
    private val rupeeFine = NumberFormat.getCurrencyInstance(Locale("en", "IN")).apply { maximumFractionDigits = 2 }

    fun rs(v: Double?) = v?.let { rupee.format(it) } ?: "—"
    fun rsFine(v: Double?) = v?.let { rupeeFine.format(it) } ?: "—"
    fun km(v: Double?) = v?.let { if (it >= 100) "%,.0f km".format(it) else "%.1f km".format(it) } ?: "—"
    fun kwh(v: Double?) = v?.let { "%.1f kWh".format(it) } ?: "—"
    fun pct(v: Double?) = v?.let { "${it.toInt()}%" } ?: "—"
    fun psi(v: Double?) = v?.let { "%.1f".format(it) } ?: "—"

    fun ago(ms: Long?): String {
        ms ?: return "never"
        val minutes = (System.currentTimeMillis() - ms) / 60_000
        return when {
            minutes < 1 -> "just now"
            minutes < 60 -> "$minutes min ago"
            minutes < 48 * 60 -> "${minutes / 60} h ${minutes % 60} min ago"
            else -> "${minutes / (24 * 60)} days ago"
        }
    }

    /** "3 hrs and 20 mins": in words, as on the widget and the charging notification. */
    fun duration(minutes: Long): String = com.anandu.windsor.domain.Durations.words(minutes)
}

/** A line of plain data text in mono. */
@Composable
fun Readout(text: String, color: Color = Palette.muted) =
    Text(text, color = color, fontFamily = Fonts.mono, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
