package com.anandu.windsor.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * A line with a soft fill under it, for a series with many points (a charge is read every two
 * minutes, so bars would be hair-thin). It draws itself left to right once, and labels only the
 * two ends and the top of the scale.
 */
@Composable
fun AreaChart(
    values: List<Double>,
    startLabel: String,
    endLabel: String,
    unit: String,
    modifier: Modifier = Modifier,
    color: Color = Palette.cyan,
    height: Dp = 130.dp,
) {
    val reduced = reducedMotion()
    val reveal = remember(values.size) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(values.size) { if (!reduced) reveal.animateTo(1f, tween(800, easing = FastOutSlowInEasing)) }
    // Top of the scale rounded up to a readable step (0.5 below 5, whole numbers above), labelled on the gridlines.
    val max = run {
        val raw = ((values.maxOrNull() ?: 0.0) * 1.1).coerceAtLeast(0.1)
        val step = if (raw <= 5) 0.5 else 1.0
        kotlin.math.ceil(raw / step) * step
    }
    fun num(v: Double) = if (v % 1.0 == 0.0) "%.0f".format(v) else "%.1f".format(v)
    Column(modifier.fillMaxWidth()) {
      Box(Modifier.fillMaxWidth().height(height)) {
        // The plot starts 16 dp down, so the top label sits above its gridline instead of on the line.
        Canvas(Modifier.fillMaxSize().padding(top = 16.dp)) {
            listOf(0.5f, 1f).forEach { f ->
                val y = size.height * (1 - f)
                drawLine(Palette.text.copy(alpha = 0.10f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
            // Baseline: zero power, in ink.
            drawLine(Palette.text.copy(alpha = 0.55f), Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            if (values.size < 2) return@Canvas
            fun pt(i: Int) = Offset(size.width * i / (values.size - 1), size.height - (values[i] / max).toFloat() * size.height)
            val line = Path().apply {
                moveTo(pt(0).x, pt(0).y)
                for (i in 1 until values.size) lineTo(pt(i).x, pt(i).y)
            }
            val fill = Path().apply {
                addPath(line)
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
            clipRect(right = size.width * reveal.value) {
                drawPath(fill, color.copy(alpha = 0.035f))
                drawPath(line, color, style = Stroke(1.75.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            if (reveal.value > 0.98f) { drawCircle(Palette.background, 5.dp.toPx(), pt(values.lastIndex)); drawCircle(color, 3.5.dp.toPx(), pt(values.lastIndex)) }
        }
        Text("${num(max)} $unit", color = Palette.muted, fontFamily = Fonts.mono, fontSize = 10.sp, modifier = Modifier.align(Alignment.TopStart))
        Text(num(max / 2), color = Palette.muted, fontFamily = Fonts.mono, fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterStart).padding(bottom = 2.dp))
      }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            Text(startLabel, color = Palette.muted, fontFamily = Fonts.mono, fontSize = 10.sp, modifier = Modifier.weight(1f))
            Text(endLabel, color = Palette.muted, fontFamily = Fonts.mono, fontSize = 10.sp)
        }
    }
}
