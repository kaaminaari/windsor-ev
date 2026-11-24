package com.anandu.windsor.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.NumberFormat
import java.util.Locale

val CardShape = RoundedCornerShape(28.dp)
val TileShape = RoundedCornerShape(20.dp)

/** Card fill: lit faintly from above, so cards read as raised on the black floor without a shadow. */
private val CardFill = Brush.verticalGradient(listOf(Color(0xFF151518), Color(0xFF0B0B0D)))

/** Frosted card: faint white gradient over the midnight background with a hairline border. */
fun Modifier.glass(shape: androidx.compose.ui.graphics.Shape = CardShape, border: Color = Palette.hairline): Modifier = this
    // On true black a shadow is invisible, so cards are lifted by a slightly lighter fill and a hairline edge.
    .clip(shape)
    .background(CardFill)
    .border(1.dp, border, shape)

@Composable
fun GlassCard(modifier: Modifier = Modifier, padding: Dp = 18.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().glass().padding(padding), content = content)
}

@Composable
fun SectionTitle(title: String, icon: ImageVector? = null, right: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, null, tint = Palette.faint, modifier = Modifier.size(16.dp))
            HGap(8.dp)
        }
        Text(
            title.uppercase(), color = Palette.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.6.sp, modifier = Modifier.weight(1f),
        )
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
        Text(label, color = Palette.faint, fontSize = 12.sp)
        Text(value, color = valueColor, fontFamily = Fonts.display, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, style = tabular())
        if (sub != null) Text(sub, color = Palette.muted, fontSize = 11.sp)
    }
}

@Composable
fun StatRow(vararg stats: Triple<String, String, Color>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        stats.forEach { (label, value, color) -> Stat(label, value, Modifier.weight(1f), color) }
    }
}

/** A small boxed stat, like the odometer / pack tiles in the prototype. */
@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = Palette.text, valueSize: androidx.compose.ui.unit.TextUnit = 19.sp) {
    Column(modifier.glass(TileShape).padding(12.dp)) {
        Text(label, color = Palette.faint, fontSize = 12.sp)
        Text(value, color = valueColor, fontFamily = Fonts.display, fontSize = valueSize, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, style = tabular())
    }
}

/** Number with a smaller, muted unit after it ("383 km", "90%"). */
@Composable
fun BigNumber(value: String, unit: String, size: TextUnit = 46.sp, color: Color = Palette.text) {
    // The number rolls digit by digit when it changes; the unit sits on the same baseline, smaller and muted.
    val big = tabular().copy(fontFamily = Fonts.display, fontSize = size, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
    Row {
        FlowNumber(value, big, color, Modifier.alignByBaseline())
        Text(unit, style = big.copy(fontSize = size * 0.48f, fontWeight = FontWeight.Medium, letterSpacing = 0.sp), color = Palette.muted, modifier = Modifier.alignByBaseline())
    }
}

enum class Tone(val fg: Color, val bg: Color, val border: Color) {
    SLATE(Color(0xFFD4D4D8), Palette.surfaceHigh, Palette.hairline),
    CYAN(Palette.lime, Palette.lime.copy(alpha = 0.12f), Palette.lime.copy(alpha = 0.32f)),
    GREEN(Palette.green, Palette.green.copy(alpha = 0.12f), Palette.green.copy(alpha = 0.32f)),
    AMBER(Palette.amber, Palette.amber.copy(alpha = 0.12f), Palette.amber.copy(alpha = 0.32f)),
    ROSE(Palette.red, Palette.red.copy(alpha = 0.12f), Palette.red.copy(alpha = 0.32f)),
}

@Composable
fun StatusChip(text: String, tone: Tone = Tone.SLATE, icon: ImageVector? = null) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(tone.bg).border(1.dp, tone.border, RoundedCornerShape(50))
            .padding(horizontal = 11.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = tone.fg, modifier = Modifier.size(14.dp))
            HGap(5.dp)
        }
        Text(text, color = tone.fg, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** Kept for the history screens; same look as a chip without an icon. */
@Composable
fun Pill(text: String, color: Color) {
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.28f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
    ) { Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Medium) }
}

enum class Connection(val label: String, val color: Color) {
    CONNECTED("Connected", Palette.green), SYNCING("Syncing", Palette.cyan), OFFLINE("Car offline", Palette.red),
}

/** Status pill with a dot that pings while connected or syncing. */
@Composable
fun ConnectionPill(state: Connection, detail: String? = null) {
    val ping = rememberInfiniteTransition(label = "ping")
    val pingT = ping.animateFloat(0f, 1f, infiniteRepeatable(tween(1300, easing = LinearEasing)), label = "pingT")
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Palette.glass).border(1.dp, Palette.hairline, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp), contentAlignment = Alignment.Center) {
            if (state != Connection.OFFLINE) {
                // Read the animation inside graphicsLayer so only this layer redraws, with no recomposition per frame.
                Box(Modifier.size(8.dp).graphicsLayer { val p = pingT.value; scaleX = 1f + p * 1.4f; scaleY = 1f + p * 1.4f; alpha = 0.6f * (1f - p) }.background(state.color, RoundedCornerShape(50)))
            }
            Box(Modifier.size(8.dp).background(state.color, RoundedCornerShape(50)))
        }
        HGap(8.dp)
        Text(state.label, color = state.color, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        if (detail != null) {
            Text(" · $detail", color = Palette.muted, fontSize = 12.sp, maxLines = 1)
        }
    }
}

/** Coloured warning row for the diagnostics list. */
@Composable
fun WarningRow(text: String, icon: ImageVector, tone: Tone) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(tone.bg).border(1.dp, tone.border, RoundedCornerShape(16.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tone.fg, modifier = Modifier.size(20.dp))
        HGap(12.dp)
        Text(text, color = tone.fg, fontSize = 14.sp)
    }
}

/** A thin rounded progress bar. */
@Composable
fun Meter(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(600), label = "meter")
    Box(modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)).background(Palette.glassStrong)) {
        Box(Modifier.fillMaxWidth(f).height(8.dp).clip(RoundedCornerShape(50)).background(color))
    }
}

/** A plain bar chart: one bar per value, labels under every [labelEvery]th bar. */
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
            val barWidth = (slot * 0.62f).coerceAtMost(28.dp.toPx())
            listOf(0.5f, 1f).forEach { f ->
                val y = size.height * (1 - f)
                drawLine(Color(0x14FFFFFF), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
            values.forEachIndexed { i, v ->
                val h = (v / max).toFloat() * size.height
                val x = i * slot + (slot - barWidth) / 2
                if (h > 0) {
                    val brush = if (highlightLast && i == values.lastIndex) {
                        Brush.verticalGradient(listOf(Palette.green, color), startY = size.height - h, endY = size.height)
                    } else {
                        Brush.verticalGradient(listOf(color.copy(alpha = 0.6f), color.copy(alpha = 0.25f)), startY = size.height - h, endY = size.height)
                    }
                    drawRoundRect(brush, Offset(x, size.height - h), Size(barWidth, h), CornerRadius(5.dp.toPx(), 5.dp.toPx()))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { i, label ->
                Text(
                    if (i % labelEvery == 0) label else "",
                    modifier = Modifier.weight(1f),
                    color = Palette.faint,
                    fontSize = 10.sp,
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
    Text(text, color = Palette.muted, fontSize = 13.sp, modifier = modifier, style = MaterialTheme.typography.bodySmall)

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

    fun duration(minutes: Long): String = if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"
}
